package io.github.aedev.flow.ui.screens.account

import android.accounts.AccountManager
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.MicroGConsentRequest
import io.github.aedev.flow.data.account.YouTubeAccountSession
import kotlinx.coroutines.flow.Flow

@Composable
internal fun rememberYouTubeWebLoginLauncher(
    onSuccess: (cookie: String, dataSyncId: String?, visitorData: String?) -> Unit,
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val latestOnSuccess by rememberUpdatedState(onSuccess)
    return rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data ?: return@rememberLauncherForActivityResult
            val cookie = data.getStringExtra(YouTubeLoginActivity.EXTRA_COOKIE) ?: return@rememberLauncherForActivityResult
            latestOnSuccess(
                cookie,
                data.getStringExtra(YouTubeLoginActivity.EXTRA_DATA_SYNC_ID),
                data.getStringExtra(YouTubeLoginActivity.EXTRA_VISITOR_DATA),
            )
        }
    }
}

@Composable
internal fun rememberMicroGPickerLauncher(
    onPicked: (accountName: String, accountType: String) -> Unit,
): ManagedActivityResultLauncher<Intent, ActivityResult> {
    val latestOnPicked by rememberUpdatedState(onPicked)
    return rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data ?: return@rememberLauncherForActivityResult
            val name = data.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            val type = data.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE)
            if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
                latestOnPicked(name, type)
            }
        }
    }
}

/**
 * Tracks a pending MicroG-RE consent round-trip across configuration changes / process death and
 * clears pending account state if the user dismisses or fails to launch the consent prompt.
 */
@Composable
internal fun CollectMicroGConsentRequests(
    context: Context,
    consentRequests: Flow<MicroGConsentRequest>,
    currentSession: () -> YouTubeAccountSession,
    onConfirmed: (accountName: String, accountType: String) -> Unit,
    onCancelled: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val latestSession by rememberUpdatedState(currentSession)
    val latestOnConfirmed by rememberUpdatedState(onConfirmed)
    val latestOnCancelled by rememberUpdatedState(onCancelled)
    val latestOnNotice by rememberUpdatedState(onNotice)

    var pendingAccountName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAccountType by rememberSaveable { mutableStateOf<String?>(null) }

    val consentLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val session = latestSession()
            val name = pendingAccountName ?: session.microgAccountName
            val type = pendingAccountType ?: session.microgAccountType
            pendingAccountName = null
            pendingAccountType = null
            if (result.resultCode == Activity.RESULT_OK) {
                if (!name.isNullOrBlank() && !type.isNullOrBlank()) {
                    latestOnConfirmed(name, type)
                }
            } else {
                latestOnCancelled()
            }
        }

    LaunchedEffect(consentRequests) {
        consentRequests.collect { request ->
            pendingAccountName = request.accountName
            pendingAccountType = request.accountType
            launchActivitySafely(
                launcher = consentLauncher,
                intent = request.intent,
                context = context,
                onFailure = { message ->
                    pendingAccountName = null
                    pendingAccountType = null
                    latestOnCancelled()
                    latestOnNotice(message)
                },
            )
        }
    }
}

internal fun launchActivitySafely(
    launcher: ManagedActivityResultLauncher<Intent, ActivityResult>,
    intent: Intent,
    context: Context,
    onFailure: (String) -> Unit,
) {
    runCatching { launcher.launch(intent) }.onFailure { err ->
        val message =
            if (err is ActivityNotFoundException) {
                context.getString(R.string.yt_account_picker_unavailable)
            } else {
                err.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.yt_account_picker_unavailable)
            }
        onFailure(message)
    }
}
