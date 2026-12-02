package io.github.aedev.flow.ui.screens.settings.integrations

import android.app.Activity
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.account.HomeFeedSourceMode
import io.github.aedev.flow.data.account.MicroGAccountHelper
import io.github.aedev.flow.data.account.MicroGConsentRequest
import io.github.aedev.flow.data.account.MicroGConsentRequiredException
import io.github.aedev.flow.data.account.YouTubeAccountManager
import io.github.aedev.flow.data.account.YouTubeAccountSession
import io.github.aedev.flow.data.account.YouTubeAccountSyncManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeAccountViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val accountManager: YouTubeAccountManager,
        private val syncManager: YouTubeAccountSyncManager,
    ) : ViewModel() {
        val session: StateFlow<YouTubeAccountSession> = accountManager.session
        val isSyncing: StateFlow<Boolean> = syncManager.isSyncing

        val isMicroGInstalled: Boolean
            get() = MicroGAccountHelper.isMicroGReInstalled(context)

        private val _notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
        val notices: SharedFlow<String> = _notices.asSharedFlow()

        private val _consentRequests = MutableSharedFlow<MicroGConsentRequest>(extraBufferCapacity = 2)
        val consentRequests: SharedFlow<MicroGConsentRequest> = _consentRequests.asSharedFlow()

        fun onWebLoginSuccess(
            cookie: String,
            dataSyncId: String?,
            visitorData: String?,
        ) {
            viewModelScope.launch {
                accountManager
                    .signInWithWebCredentials(cookie, dataSyncId, visitorData)
                    .onSuccess {
                        syncManager
                            .syncNow()
                            .onSuccess { report ->
                                _notices.tryEmit(report.toSummary())
                            }.onFailure { err ->
                                _notices.tryEmit(err.message ?: "Sync failed")
                            }
                    }.onFailure { err ->
                        _notices.tryEmit(err.message ?: "Sign-in failed")
                    }
            }
        }

        fun onMicroGAccountPicked(
            accountName: String,
            accountType: String,
            activity: Activity? = null,
        ) {
            viewModelScope.launch {
                accountManager
                    .linkMicroGAccount(accountName, accountType, activity)
                    .onSuccess {
                        syncManager
                            .syncNow()
                            .onSuccess { report ->
                                _notices.tryEmit(report.toSummary())
                            }.onFailure { err ->
                                _notices.tryEmit(err.message ?: "Sync failed")
                            }
                    }.onFailure { err ->
                        if (err is MicroGConsentRequiredException) {
                            _consentRequests.tryEmit(
                                MicroGConsentRequest(
                                    accountName = accountName,
                                    accountType = accountType,
                                    intent = err.consentIntent,
                                ),
                            )
                        } else {
                            _notices.tryEmit(err.message ?: "MicroG-RE sign-in failed")
                        }
                    }
            }
        }

        fun onMicroGConsentCancelled() {
            viewModelScope.launch {
                accountManager.clearPendingMicroGAccount()
            }
        }

        fun reportNotice(message: String) {
            _notices.tryEmit(message)
        }

        fun syncNow() {
            viewModelScope.launch {
                syncManager
                    .syncNow()
                    .onSuccess { report -> _notices.tryEmit(report.toSummary()) }
                    .onFailure { err -> _notices.tryEmit(err.message ?: "Sync failed") }
            }
        }

        fun signOut() {
            viewModelScope.launch {
                accountManager.signOut()
            }
        }

        fun setFeedMode(mode: HomeFeedSourceMode) {
            viewModelScope.launch { accountManager.setFeedMode(mode) }
        }

        fun setSyncSubscriptions(enabled: Boolean) {
            viewModelScope.launch { accountManager.setSyncSubscriptions(enabled) }
        }

        fun setSyncHistory(enabled: Boolean) {
            viewModelScope.launch { accountManager.setSyncHistory(enabled) }
        }

        fun setSyncLikesAndPlaylists(enabled: Boolean) {
            viewModelScope.launch { accountManager.setSyncLikesAndPlaylists(enabled) }
        }

        fun setTwoWayActions(enabled: Boolean) {
            viewModelScope.launch { accountManager.setTwoWayActions(enabled) }
        }

        fun setLearnFromSyncedHistory(enabled: Boolean) {
            viewModelScope.launch { accountManager.setLearnFromSyncedHistory(enabled) }
        }
    }
