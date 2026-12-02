package io.github.aedev.flow.data.account

import android.app.Activity
import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.innertube.YouTube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "YouTubeAccountManager"

@Singleton
class YouTubeAccountManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val store: YouTubeAccountStore,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val initMutex = Mutex()

        @Volatile
        private var initialized = false

        @Volatile
        private var latestOAuthToken: String? = null

        val session: StateFlow<YouTubeAccountSession> = store.session

        fun initializeOnStartup() {
            YouTube.oauthTokenProvider = {
                (latestOAuthToken ?: store.session.value.oauthAccessToken)?.takeIf { it.isNotBlank() }
            }
            scope.launch {
                try {
                    val current = ensureInitialized()
                    if (current.isSignedIn &&
                        current.hasMicrogAccount &&
                        !current.microgAccountName.isNullOrBlank() &&
                        !current.microgAccountType.isNullOrBlank()
                    ) {
                        refreshMicroGTokenSilently(current.microgAccountName, current.microgAccountType)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Startup account initialization failed: ${e.message}")
                }
            }
        }

        suspend fun ensureInitialized(): YouTubeAccountSession {
            if (initialized) return store.readCurrent()
            return initMutex.withLock {
                val current = store.readCurrent()
                if (!initialized) {
                    applyToYouTube(current)
                    initialized = true
                }
                current
            }
        }

        suspend fun signInWithWebCredentials(
            cookie: String,
            dataSyncId: String?,
            visitorData: String?,
        ): Result<YouTubeAccountSession> =
            try {
                val next =
                    store.update { current ->
                        val sameCookie = current.cookie == cookie
                        current.copy(
                            cookie = cookie,
                            dataSyncId = dataSyncId?.takeIf { it.isNotBlank() } ?: current.dataSyncId.takeIf { sameCookie },
                            visitorData = visitorData?.takeIf { it.isNotBlank() } ?: current.visitorData,
                            accountName = current.accountName.takeIf { sameCookie },
                            accountEmail = current.accountEmail.takeIf { sameCookie },
                            channelHandle = current.channelHandle.takeIf { sameCookie },
                            avatarUrl = current.avatarUrl.takeIf { sameCookie },
                            lastSyncError = null,
                        )
                    }
                applyToYouTube(next)
                initialized = true
                refreshAccountProfile()
                Result.success(store.readCurrent())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }

        suspend fun linkMicroGAccount(
            accountName: String,
            accountType: String,
            activity: Activity? = null,
        ): Result<YouTubeAccountSession> =
            try {
                val previous = store.readCurrent()
                // Persist pending MicroG account identity before fetching token so a consent
                // round-trip can recover accountName/type on RESULT_OK. isSignedIn stays false
                // until oauthAccessToken is populated.
                store.update { current ->
                    current.copy(
                        microgAccountName = accountName,
                        microgAccountType = accountType,
                        oauthAccessToken = null,
                        lastSyncError = null,
                    )
                }
                val tokenResult =
                    MicroGAccountHelper.fetchOAuthToken(
                        context = context,
                        accountName = accountName,
                        accountType = accountType,
                        activity = activity,
                    )
                val token =
                    tokenResult.getOrElse { err ->
                        if (err !is MicroGConsentRequiredException) {
                            restorePreviousMicroGIfUnset(previous)
                        }
                        throw err
                    }
                val next =
                    store.update { current ->
                        current.copy(
                            microgAccountName = accountName,
                            microgAccountType = accountType,
                            oauthAccessToken = token,
                            accountEmail = current.accountEmail ?: accountName,
                            accountName = current.accountName ?: accountName.substringBefore('@'),
                            lastSyncError = null,
                        )
                    }
                applyToYouTube(next)
                initialized = true
                refreshAccountProfile()
                Result.success(store.readCurrent())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }

        suspend fun clearPendingMicroGAccount() {
            store.update { current ->
                if (current.oauthAccessToken.isNullOrBlank()) {
                    current.copy(microgAccountName = null, microgAccountType = null)
                } else {
                    current
                }
            }
        }

        private suspend fun restorePreviousMicroGIfUnset(previous: YouTubeAccountSession) {
            store.update { current ->
                if (current.oauthAccessToken.isNullOrBlank()) {
                    current.copy(
                        microgAccountName = previous.microgAccountName,
                        microgAccountType = previous.microgAccountType,
                        oauthAccessToken = previous.oauthAccessToken,
                    )
                } else {
                    current
                }
            }
        }

        suspend fun refreshMicroGTokenSilently(
            accountName: String,
            accountType: String,
        ): String? {
            val result = MicroGAccountHelper.fetchOAuthToken(context, accountName, accountType, activity = null)
            val token = result.getOrNull()
            if (!token.isNullOrBlank()) {
                val next =
                    store.update { current ->
                        current.copy(oauthAccessToken = token)
                    }
                applyToYouTube(next)
            } else {
                Log.d(TAG, "Silent MicroG token refresh skipped: ${result.exceptionOrNull()?.message}")
            }
            return token
        }

        suspend fun refreshAccountProfile() {
            val current = store.readCurrent()
            if (!current.isSignedIn) return
            applyToYouTube(current)
            val info = YouTube.accountInfo().getOrNull() ?: return
            store.update { latest ->
                latest.copy(
                    accountName = info.name.ifBlank { latest.accountName },
                    accountEmail = info.email?.takeIf { it.isNotBlank() } ?: latest.accountEmail,
                    channelHandle = info.channelHandle?.takeIf { it.isNotBlank() } ?: latest.channelHandle,
                    avatarUrl = info.thumbnailUrl?.takeIf { it.isNotBlank() } ?: latest.avatarUrl,
                )
            }
        }

        suspend fun signOut() {
            val current = store.readCurrent()
            val oldToken = current.oauthAccessToken
            val oldType = current.microgAccountType
            if (!oldToken.isNullOrBlank() && !oldType.isNullOrBlank()) {
                MicroGAccountHelper.invalidateToken(context, oldType, oldToken)
            }
            val cleared = store.clearAuth()
            applyToYouTube(cleared)
        }

        suspend fun setFeedMode(mode: HomeFeedSourceMode) {
            store.update { it.copy(feedMode = mode) }
        }

        suspend fun setSyncSubscriptions(enabled: Boolean) {
            store.update { it.copy(syncSubscriptions = enabled) }
        }

        suspend fun setSyncHistory(enabled: Boolean) {
            store.update { it.copy(syncHistory = enabled) }
        }

        suspend fun setSyncLikesAndPlaylists(enabled: Boolean) {
            store.update { it.copy(syncLikesAndPlaylists = enabled) }
        }

        suspend fun setTwoWayActions(enabled: Boolean) {
            store.update { it.copy(twoWayActions = enabled) }
        }

        suspend fun setLearnFromSyncedHistory(enabled: Boolean) {
            store.update { it.copy(learnFromSyncedHistory = enabled) }
        }

        private fun applyToYouTube(session: YouTubeAccountSession) {
            latestOAuthToken = session.oauthAccessToken
            YouTube.cookie = session.cookie
            YouTube.dataSyncId = session.dataSyncId
            if (!session.visitorData.isNullOrBlank()) {
                YouTube.visitorData = session.visitorData
            }
            YouTube.useLoginForBrowse = session.isSignedIn
        }

        internal fun applySessionToYouTube(session: YouTubeAccountSession) {
            applyToYouTube(session)
        }
    }
