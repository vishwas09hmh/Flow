package io.github.aedev.flow.data.account

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.youtubeAccountDataStore: DataStore<Preferences> by safePreferencesDataStore(
    name = "youtube_account_session",
    scope = StoreScope.PROFILE_PRIVATE,
)

@Singleton
class YouTubeAccountStore
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            }

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val initialLoaded = CompletableDeferred<Unit>()

        /** Emits only persisted session changes from disk (never a synthetic pre-load default). */
        val persistedSession: Flow<YouTubeAccountSession> =
            context.youtubeAccountDataStore.data
                .map(::decode)
                .onEach { initialLoaded.complete(Unit) }
                .distinctUntilChanged()

        val session: StateFlow<YouTubeAccountSession> =
            persistedSession.stateIn(scope, SharingStarted.Eagerly, YouTubeAccountSession())

        suspend fun awaitLoaded() {
            initialLoaded.await()
        }

        suspend fun readCurrent(): YouTubeAccountSession =
            decode(context.youtubeAccountDataStore.data.first()).also {
                initialLoaded.complete(Unit)
            }

        suspend fun update(transform: (YouTubeAccountSession) -> YouTubeAccountSession): YouTubeAccountSession {
            var updated = YouTubeAccountSession()
            context.youtubeAccountDataStore.edit { prefs ->
                val next = transform(decode(prefs))
                updated = next
                prefs[SESSION_KEY] = json.encodeToString(YouTubeAccountSession.serializer(), next)
            }
            return updated
        }

        suspend fun clearAuth(): YouTubeAccountSession =
            update { current ->
                current.copy(
                    cookie = null,
                    dataSyncId = null,
                    visitorData = null,
                    microgAccountName = null,
                    microgAccountType = null,
                    oauthAccessToken = null,
                    accountName = null,
                    accountEmail = null,
                    channelHandle = null,
                    avatarUrl = null,
                    lastSyncedAt = 0L,
                    lastSyncSummary = null,
                    lastSyncError = null,
                )
            }

        private fun decode(prefs: Preferences): YouTubeAccountSession {
            val raw = prefs[SESSION_KEY] ?: return YouTubeAccountSession()
            return runCatching {
                json.decodeFromString(YouTubeAccountSession.serializer(), raw)
            }.getOrDefault(YouTubeAccountSession())
        }

        private companion object {
            val SESSION_KEY = stringPreferencesKey("session_json")
        }
    }
