package io.github.aedev.flow.data.account

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.ChannelSubscription
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.YouTubeAccountFeedParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "YouTubeAccountSync"

data class AccountSyncReport(
    val subscriptionsAdded: Int = 0,
    val historyImported: Int = 0,
    val likesImported: Int = 0,
    val playlistsSynced: Int = 0,
) {
    fun toSummary(): String =
        listOfNotNull(
            "$subscriptionsAdded subs".takeIf { subscriptionsAdded > 0 },
            "$historyImported history".takeIf { historyImported > 0 },
            "$likesImported likes".takeIf { likesImported > 0 },
            "$playlistsSynced playlists".takeIf { playlistsSynced > 0 },
        ).joinToString(" · ").ifBlank { "Up to date" }
}

@Singleton
class YouTubeAccountSyncManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val accountStore: YouTubeAccountStore,
        private val accountManager: YouTubeAccountManager,
        private val subscriptionRepository: SubscriptionRepository,
        private val viewHistory: ViewHistory,
        private val likedVideosRepository: LikedVideosRepository,
        private val playlistRepository: PlaylistRepository,
    ) {
        private val syncMutex = Mutex()
        private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private val _isSyncing = MutableStateFlow(false)
        val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

        private val _syncCompleted = MutableSharedFlow<AccountSyncReport>(extraBufferCapacity = 4)
        val syncCompleted: SharedFlow<AccountSyncReport> = _syncCompleted.asSharedFlow()

        suspend fun ensureSessionInitialized(): YouTubeAccountSession = accountManager.ensureInitialized()

        suspend fun syncNow(): Result<AccountSyncReport> =
            syncMutex.withLock {
                val session = accountManager.ensureInitialized()
                if (!session.isSignedIn) {
                    return@withLock Result.failure(IllegalStateException("Not signed in to a YouTube account."))
                }
                _isSyncing.value = true
                try {
                    ensureFreshAuth(session)
                    accountManager.refreshAccountProfile()

                    val subsCount =
                        if (session.syncSubscriptions) {
                            syncSubscriptionsFromYouTube()
                        } else {
                            0
                        }
                    val historyCount =
                        if (session.syncHistory) {
                            syncHistoryFromYouTube(learnSignals = session.learnFromSyncedHistory)
                        } else {
                            0
                        }
                    val (likesCount, playlistsCount) =
                        if (session.syncLikesAndPlaylists) {
                            syncLikesAndPlaylistsFromYouTube()
                        } else {
                            0 to 0
                        }

                    val report =
                        AccountSyncReport(
                            subscriptionsAdded = subsCount,
                            historyImported = historyCount,
                            likesImported = likesCount,
                            playlistsSynced = playlistsCount,
                        )
                    accountStore.update { latest ->
                        latest.copy(
                            lastSyncedAt = System.currentTimeMillis(),
                            lastSyncSummary = report.toSummary(),
                            lastSyncError = null,
                        )
                    }
                    _syncCompleted.tryEmit(report)
                    Result.success(report)
                } catch (e: CancellationException) {
                    throw e
                } catch (err: Throwable) {
                    Log.w(TAG, "YouTube sync failed: ${err.message}", err)
                    accountStore.update { latest ->
                        latest.copy(lastSyncError = err.message ?: "Sync failed")
                    }
                    Result.failure(err)
                } finally {
                    _isSyncing.value = false
                }
            }

        suspend fun fetchAccountHomePage(continuation: String? = null): Result<YouTubeAccountFeedParser.VideoPage> =
            try {
                val session = accountManager.ensureInitialized()
                check(session.isSignedIn) { "YouTube account not signed in." }
                ensureFreshAuth(session)
                val root =
                    YouTube
                        .browseMainJson(
                            browseId = if (continuation == null) BROWSE_HOME else null,
                            continuation = continuation,
                            setLogin = true,
                        ).getOrThrow()
                Result.success(YouTubeAccountFeedParser.parseAccountHomePage(root))
            } catch (e: CancellationException) {
                throw e
            } catch (err: Throwable) {
                Result.failure(err)
            }

        fun pushSubscriptionAsync(
            channelId: String,
            subscribed: Boolean,
        ) {
            if (channelId.isBlank()) return
            ioScope.launch {
                try {
                    val session = accountManager.ensureInitialized()
                    if (!session.isSignedIn || !session.twoWayActions) return@launch
                    ensureFreshAuth(session)
                    YouTube.subscribeChannel(channelId, subscribed).onFailure { err ->
                        Log.w(TAG, "Two-way subscribe sync failed for $channelId: ${err.message}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.w(TAG, "Two-way subscribe sync failed for $channelId: ${e.message}")
                }
            }
        }

        fun pushLikeAsync(
            videoId: String,
            liked: Boolean,
        ) {
            if (videoId.isBlank()) return
            ioScope.launch {
                try {
                    val session = accountManager.ensureInitialized()
                    if (!session.isSignedIn || !session.twoWayActions) return@launch
                    ensureFreshAuth(session)
                    YouTube.likeVideo(videoId, liked).onFailure { err ->
                        Log.w(TAG, "Two-way like sync failed for $videoId: ${err.message}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Log.w(TAG, "Two-way like sync failed for $videoId: ${e.message}")
                }
            }
        }

        private suspend fun ensureFreshAuth(session: YouTubeAccountSession) {
            accountManager.applySessionToYouTube(session)
            if (!session.hasWebSession &&
                session.hasMicrogAccount &&
                !session.microgAccountName.isNullOrBlank() &&
                !session.microgAccountType.isNullOrBlank()
            ) {
                accountManager.refreshMicroGTokenSilently(
                    accountName = session.microgAccountName,
                    accountType = session.microgAccountType,
                )
            }
        }

        private suspend fun syncSubscriptionsFromYouTube(): Int {
            val tombstones = subscriptionRepository.unsubscribedTombstones().keys
            val existingIds = subscriptionRepository.getAllSubscriptionIds().toHashSet()
            val channels = mutableListOf<ChannelSubscription>()
            var continuation: String? = null
            var pages = 0

            do {
                val result =
                    YouTube.browseMainJson(
                        browseId = if (continuation == null) BROWSE_CHANNELS else null,
                        continuation = continuation,
                        setLogin = true,
                    )
                val root = if (continuation == null) result.getOrThrow() else result.getOrNull() ?: break
                val page = YouTubeAccountFeedParser.parseSubscribedChannels(root)
                page.channels.forEach { ch ->
                    if (ch.id !in tombstones) {
                        channels +=
                            ChannelSubscription(
                                channelId = ch.id,
                                channelName = ch.name,
                                channelThumbnail = ch.thumbnailUrl,
                            )
                    }
                }
                continuation = page.continuation
                pages++
            } while (continuation != null && pages < MAX_SUBSCRIPTION_PAGES)

            val unique = channels.distinctBy { it.channelId }
            if (unique.isNotEmpty()) {
                subscriptionRepository.subscribeAll(unique)
                val newNames = unique.filter { it.channelId !in existingIds }.map { it.channelName }.filter { it.isNotBlank() }
                if (newNames.isNotEmpty()) {
                    try {
                        FlowNeuroEngine.bootstrapFromSubscriptions(context, newNames)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.w(TAG, "Failed to bootstrap subscriptions into FlowNeuro: ${e.message}")
                    }
                }
            }
            return unique.count { it.channelId !in existingIds }
        }

        private suspend fun syncHistoryFromYouTube(learnSignals: Boolean): Int {
            val videos = mutableListOf<Video>()
            var continuation: String? = null
            var pages = 0

            do {
                val result =
                    YouTube.browseMainJson(
                        browseId = if (continuation == null) BROWSE_HISTORY else null,
                        continuation = continuation,
                        setLogin = true,
                    )
                val root = if (continuation == null) result.getOrThrow() else result.getOrNull() ?: break
                val page = YouTubeAccountFeedParser.parseHistoryVideos(root)
                videos += page.videos
                continuation = page.continuation
                pages++
            } while (continuation != null && pages < MAX_HISTORY_PAGES)

            val unique = videos.distinctBy { it.id }
            if (unique.isEmpty()) return 0

            val existingIds = viewHistory.getEntries(unique.map { it.id }).mapTo(HashSet()) { it.videoId }
            val now = System.currentTimeMillis()
            val entries =
                unique.mapIndexed { idx, video ->
                    VideoHistoryEntry(
                        videoId = video.id,
                        position = 0L,
                        duration = video.duration * 1000L,
                        timestamp = now - idx * 1000L,
                        title = video.title,
                        thumbnailUrl = video.thumbnailUrl,
                        channelName = video.channelName,
                        channelId = video.channelId,
                        isMusic = video.isMusic,
                        isShort = video.isShort,
                    )
                }
            viewHistory.bulkSaveHistoryEntries(entries)

            val newlyImported = unique.filter { it.id !in existingIds }
            if (learnSignals && newlyImported.isNotEmpty()) {
                val channels = newlyImported.map { it.channelName }.filter { it.isNotBlank() }.distinct()
                if (channels.isNotEmpty()) {
                    try {
                        FlowNeuroEngine.bootstrapFromSubscriptions(context, channels)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.w(TAG, "Failed to bootstrap history into FlowNeuro: ${e.message}")
                    }
                }
            }
            return newlyImported.size
        }

        private suspend fun syncLikesAndPlaylistsFromYouTube(): Pair<Int, Int> {
            val likedRoot = YouTube.browseMainJson(browseId = BROWSE_LIKED_VIDEOS, setLogin = true).getOrThrow()
            val likedPage = YouTubeAccountFeedParser.parsePlaylistVideos(likedRoot)
            val now = System.currentTimeMillis()
            val toImport =
                likedPage.videos.mapIndexed { idx, video ->
                    LikedVideoInfo(
                        videoId = video.id,
                        title = video.title,
                        thumbnail = video.thumbnailUrl,
                        channelName = video.channelName,
                        channelId = video.channelId.takeIf { it.isNotBlank() },
                        likedAt = now - idx * 1000L,
                        durationSeconds = video.duration,
                        isMusic = video.isMusic,
                    )
                }
            val likesAdded = likedVideosRepository.importLikes(toImport).size

            var playlistsSynced = 0
            val libraryRoot = YouTube.browseMainJson(browseId = BROWSE_LIBRARY, setLogin = true).getOrThrow()
            val playlists =
                YouTubeAccountFeedParser
                    .parseLibraryPlaylists(libraryRoot)
                    .filterNot {
                        val remoteId = it.id.removePrefix("VL")
                        remoteId == "LL" || remoteId == "WL" || remoteId == "LM"
                    }.take(MAX_SYNCED_PLAYLISTS)
            playlists.forEach { playlist ->
                val remoteId = playlist.id.removePrefix("VL")
                val localId = YT_PLAYLIST_PREFIX + remoteId
                val plRoot =
                    YouTube
                        .browseMainJson(browseId = "VL$remoteId", setLogin = true)
                        .getOrNull()
                if (plRoot != null) {
                    val videos = YouTubeAccountFeedParser.parsePlaylistVideos(plRoot).videos
                    if (playlistRepository.getPlaylistEntity(localId) == null) {
                        playlistRepository.saveExternalVideoPlaylist(
                            id = localId,
                            name = playlist.name,
                            description = playlist.description,
                            thumbnailUrl = playlist.thumbnailUrl,
                        )
                    }
                    if (videos.isNotEmpty()) {
                        playlistRepository.syncSavedPlaylistVideos(localId, videos)
                    }
                    playlistsSynced++
                }
            }
            return likesAdded to playlistsSynced
        }

        private companion object {
            const val BROWSE_HOME = "FEwhat_to_watch"
            const val BROWSE_CHANNELS = "FEchannels"
            const val BROWSE_HISTORY = "FEhistory"
            const val BROWSE_LIBRARY = "FElibrary"
            const val BROWSE_LIKED_VIDEOS = "VLLL"
            const val YT_PLAYLIST_PREFIX = "yt_sync_"
            const val MAX_SUBSCRIPTION_PAGES = 5
            const val MAX_HISTORY_PAGES = 2
            const val MAX_SYNCED_PLAYLISTS = 10
        }
    }
