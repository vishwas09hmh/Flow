package io.github.aedev.flow.ui.screens.settings.integrations

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.HomeFeedSourceMode
import io.github.aedev.flow.data.account.MicroGAccountHelper
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import io.github.aedev.flow.ui.components.settings.info
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.option
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.screens.account.CollectMicroGConsentRequests
import io.github.aedev.flow.ui.screens.account.YouTubeLoginActivity
import io.github.aedev.flow.ui.screens.account.launchActivitySafely
import io.github.aedev.flow.ui.screens.account.rememberMicroGPickerLauncher
import io.github.aedev.flow.ui.screens.account.rememberYouTubeWebLoginLauncher
import io.github.aedev.flow.ui.screens.settings.index.YouTubeAccountIndex
import io.github.aedev.flow.utils.AppLanguageManager

private const val MICROG_DOWNLOAD_URL = "https://github.com/MorpheApp/MicroG-RE/releases/latest"

@Composable
internal fun YouTubeAccountSettingsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit,
    viewModel: YouTubeAccountViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val session by viewModel.session.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var showMicroGMissingDialog by rememberSaveable { mutableStateOf(false) }

    val webLoginLauncher = rememberYouTubeWebLoginLauncher(viewModel::onWebLoginSuccess)
    val microGPickerLauncher =
        rememberMicroGPickerLauncher { name, type ->
            viewModel.onMicroGAccountPicked(name, type, AppLanguageManager.activityContext(context))
        }

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.notices.collect { snackbarHostState.showSnackbar(it) }
    }
    CollectMicroGConsentRequests(
        context = context,
        consentRequests = viewModel.consentRequests,
        currentSession = { session },
        onConfirmed = { name, type ->
            viewModel.onMicroGAccountPicked(name, type, AppLanguageManager.activityContext(context))
        },
        onCancelled = viewModel::onMicroGConsentCancelled,
        onNotice = viewModel::reportNotice,
    )

    val statusText =
        if (session.isSignedIn) {
            val label = session.displayLabel.ifBlank { stringResource(R.string.yt_account_title) }
            val detail =
                listOfNotNull(
                    session.accountEmail?.takeIf { it != label },
                    session.channelHandle,
                    session.lastSyncSummary?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
            if (detail.isNotBlank()) {
                "${stringResource(R.string.yt_account_signed_in_as, label)}\n$detail"
            } else {
                stringResource(R.string.yt_account_signed_in_as, label)
            }
        } else {
            stringResource(R.string.yt_account_signed_out)
        }

    val lastSyncedText =
        if (session.lastSyncedAt > 0L) {
            stringResource(
                R.string.yt_account_last_synced,
                DateUtils.getRelativeTimeSpanString(session.lastSyncedAt).toString(),
            )
        } else {
            stringResource(R.string.yt_account_never_synced)
        }
    val syncingLabel = stringResource(R.string.yt_account_syncing)
    val hybridLabel = stringResource(R.string.yt_account_feed_mode_hybrid)
    val hybridDesc = stringResource(R.string.yt_account_feed_mode_hybrid_desc)
    val flowNeuroLabel = stringResource(R.string.yt_account_feed_mode_flow_neuro)
    val flowNeuroDesc = stringResource(R.string.yt_account_feed_mode_flow_neuro_desc)
    val youtubeFeedLabel = stringResource(R.string.yt_account_feed_mode_youtube)
    val youtubeFeedDesc = stringResource(R.string.yt_account_feed_mode_youtube_desc)

    SettingsPage(
        title = stringResource(R.string.yt_account_title),
        onBack = onBack,
        highlight = highlight,
        snackbarHostState = snackbarHostState,
    ) {
        val accountStatusValue =
            listOfNotNull(
                statusText,
                session.lastSyncError?.takeIf { it.isNotBlank() },
            ).joinToString("\n")
        group(key = "yt.account.connection") {
            info(
                entry = YouTubeAccountIndex.accountStatus,
                value = accountStatusValue,
                icon = Icons.Outlined.AccountCircle,
            )
            nav(
                entry = YouTubeAccountIndex.signInGoogle,
                showChevron = false,
                icon = Icons.Outlined.AccountCircle,
                onClick = {
                    launchActivitySafely(
                        launcher = webLoginLauncher,
                        intent = Intent(context, YouTubeLoginActivity::class.java),
                        context = context,
                        onFailure = viewModel::reportNotice,
                    )
                },
            )
            nav(
                entry = YouTubeAccountIndex.linkMicroG,
                showChevron = false,
                icon = Icons.Outlined.AccountCircle,
                onClick = {
                    if (viewModel.isMicroGInstalled) {
                        launchActivitySafely(
                            launcher = microGPickerLauncher,
                            intent = MicroGAccountHelper.createAccountPickerIntent(),
                            context = context,
                            onFailure = viewModel::reportNotice,
                        )
                    } else {
                        showMicroGMissingDialog = true
                    }
                },
            )
            if (session.isSignedIn) {
                nav(
                    entry = YouTubeAccountIndex.syncNow,
                    value = if (isSyncing) syncingLabel else lastSyncedText,
                    enabled = !isSyncing,
                    showChevron = false,
                    icon = Icons.Outlined.Sync,
                    onClick = viewModel::syncNow,
                )
                nav(
                    entry = YouTubeAccountIndex.signOut,
                    showChevron = false,
                    icon = Icons.Outlined.Logout,
                    onClick = viewModel::signOut,
                )
            }
        }

        group(key = YouTubeAccountIndex.feedMode.key, header = R.string.yt_account_feed_mode_title) {
            option(
                key = "yt.account.feed_mode.hybrid",
                label = hybridLabel,
                supportingText = hybridDesc,
                selected = session.feedMode == HomeFeedSourceMode.HYBRID,
                onClick = { viewModel.setFeedMode(HomeFeedSourceMode.HYBRID) },
            )
            option(
                key = "yt.account.feed_mode.flow_neuro",
                label = flowNeuroLabel,
                supportingText = flowNeuroDesc,
                selected = session.feedMode == HomeFeedSourceMode.FLOW_NEURO,
                onClick = { viewModel.setFeedMode(HomeFeedSourceMode.FLOW_NEURO) },
            )
            option(
                key = "yt.account.feed_mode.youtube",
                label = youtubeFeedLabel,
                supportingText = youtubeFeedDesc,
                selected = session.feedMode == HomeFeedSourceMode.YOUTUBE_FEED,
                onClick = { viewModel.setFeedMode(HomeFeedSourceMode.YOUTUBE_FEED) },
            )
        }

        group(key = "yt.account.sync", header = R.string.yt_account_sync_header) {
            switch(
                entry = YouTubeAccountIndex.syncSubscriptions,
                checked = session.syncSubscriptions,
                onCheckedChange = viewModel::setSyncSubscriptions,
                icon = Icons.Outlined.Subscriptions,
            )
            switch(
                entry = YouTubeAccountIndex.syncHistory,
                checked = session.syncHistory,
                onCheckedChange = viewModel::setSyncHistory,
                icon = Icons.Outlined.History,
            )
            switch(
                entry = YouTubeAccountIndex.syncLikes,
                checked = session.syncLikesAndPlaylists,
                onCheckedChange = viewModel::setSyncLikesAndPlaylists,
                icon = Icons.Outlined.PlaylistPlay,
            )
            switch(
                entry = YouTubeAccountIndex.twoWayActions,
                checked = session.twoWayActions,
                onCheckedChange = viewModel::setTwoWayActions,
                icon = Icons.Outlined.DynamicFeed,
            )
            switch(
                entry = YouTubeAccountIndex.learnFromSyncedHistory,
                checked = session.learnFromSyncedHistory,
                onCheckedChange = viewModel::setLearnFromSyncedHistory,
                icon = Icons.Outlined.Psychology,
            )
        }

        group(key = "yt.account.taste") {
            nav(
                entry = YouTubeAccountIndex.tasteShortcut,
                icon = Icons.Outlined.Tune,
                onClick = { onNavigate(SettingsTarget(SettingsDestination.TASTE)) },
            )
        }
    }

    if (showMicroGMissingDialog) {
        FlowAlertDialog(
            onDismissRequest = { showMicroGMissingDialog = false },
            title = { Text(stringResource(R.string.yt_account_link_microg)) },
            text = {
                Column {
                    Text(stringResource(R.string.yt_account_microg_missing))
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.yt_account_sign_in_google_summary))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicroGMissingDialog = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MICROG_DOWNLOAD_URL)))
                        }
                    },
                ) { Text(stringResource(R.string.yt_account_microg_get)) }
            },
            dismissButton = {
                TextButton(onClick = { showMicroGMissingDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
