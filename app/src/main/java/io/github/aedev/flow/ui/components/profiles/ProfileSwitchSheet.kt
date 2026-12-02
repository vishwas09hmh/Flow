package io.github.aedev.flow.ui.components.profiles

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.HomeFeedSourceMode
import io.github.aedev.flow.data.account.MicroGAccountHelper
import io.github.aedev.flow.data.account.YouTubeAccountSession
import io.github.aedev.flow.data.profile.Profile
import io.github.aedev.flow.data.profile.ProfileRegistry
import io.github.aedev.flow.data.profile.displayName
import io.github.aedev.flow.ui.components.layout.LocalFlowSnackbarHostState
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSectionHeader
import io.github.aedev.flow.ui.components.shared.FlowSegmentedGap
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionRow
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsGroup
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionsSheet
import io.github.aedev.flow.ui.screens.account.CollectMicroGConsentRequests
import io.github.aedev.flow.ui.screens.account.YouTubeLoginActivity
import io.github.aedev.flow.ui.screens.account.launchActivitySafely
import io.github.aedev.flow.ui.screens.account.rememberMicroGPickerLauncher
import io.github.aedev.flow.ui.screens.account.rememberYouTubeWebLoginLauncher
import io.github.aedev.flow.utils.AppLanguageManager

private const val MICROG_DOWNLOAD_URL = "https://github.com/MorpheApp/MicroG-RE/releases/latest"

internal data class YouTubeAccountSheetActions(
    val session: YouTubeAccountSession,
    val isSyncing: Boolean,
    val onAddAccount: () -> Unit,
    val onSyncNow: () -> Unit,
    val onOpenAccountSettings: () -> Unit,
)

private val TopBarAvatarSize = 32.dp
private val FooterPadding = 20.dp
private val GroupSpacing = 16.dp

/** Tells why a switch through [viewModel] didn't happen. */
@Composable
fun SwitchRefusals(viewModel: ProfileSwitchViewModel) {
    val refused by viewModel.refused.collectAsStateWithLifecycle()
    val snackbarHostState = LocalFlowSnackbarHostState.current
    val refusedText = refused?.let { stringResource(switchRefusalText(it.reason)) }
    LaunchedEffect(refused) {
        if (refusedText == null) return@LaunchedEffect
        try {
            snackbarHostState?.showSnackbar(refusedText)
        } finally {
            viewModel.consumeRefused()
        }
    }
}

/** Shows YouTube account sync notices and handles MicroG-RE consent prompts once per [viewModel]. */
@Composable
fun YouTubeAccountAlerts(viewModel: ProfileSwitchViewModel) {
    val context = LocalContext.current
    val snackbarHostState = LocalFlowSnackbarHostState.current
    val youtubeSession by viewModel.youtubeSession.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.accountNotices.collect { msg -> snackbarHostState?.showSnackbar(msg) }
    }
    CollectMicroGConsentRequests(
        context = context,
        consentRequests = viewModel.microGConsentRequests,
        currentSession = { youtubeSession },
        onConfirmed = { name, type ->
            viewModel.onMicroGAccountPicked(name, type, AppLanguageManager.activityContext(context))
        },
        onCancelled = viewModel::onMicroGConsentCancelled,
        onNotice = viewModel::reportNotice,
    )
}

/**
 * The running profile's avatar as a top bar action, opening the way to switch, add or manage profiles, and to
 * Settings [withSettings]. It shows with a single profile too, so the feature can be found. The caller shows
 * [SwitchRefusals] and [YouTubeAccountAlerts] once for [viewModel], since several bars can share it.
 */
@Composable
fun ProfileTopBarAction(
    withSettings: Boolean,
    onOpenSettings: () -> Unit,
    onOpenSettingsPage: (SettingsTarget) -> Unit,
    viewModel: ProfileSwitchViewModel,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val youtubeSession by viewModel.youtubeSession.collectAsStateWithLifecycle()
    val youtubeSyncing by viewModel.youtubeSyncing.collectAsStateWithLifecycle()
    val running = state?.profiles?.firstOrNull { it.id == viewModel.runningId } ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    var showAddYouTubeAccount by rememberSaveable { mutableStateOf(false) }
    var showMicroGMissing by rememberSaveable { mutableStateOf(false) }

    val webLoginLauncher = rememberYouTubeWebLoginLauncher(viewModel::onWebLoginSuccess)
    val microGPickerLauncher =
        rememberMicroGPickerLauncher { name, type ->
            viewModel.onMicroGAccountPicked(name, type, AppLanguageManager.activityContext(context))
        }

    val description =
        stringResource(
            if (withSettings) R.string.profiles_action_settings_description else R.string.profiles_action_description,
            running.displayName(context),
        )

    IconButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = description }) {
        ProfileAvatar(running, size = TopBarAvatarSize)
    }

    if (open) {
        ProfileSwitchSheet(
            profiles = state?.profiles.orEmpty(),
            runningId = viewModel.runningId,
            onSwitch = viewModel::switchTo,
            onAdd = { onOpenSettingsPage(SettingsTarget(SettingsDestination.PROFILE_EDIT)) },
            onManage = { onOpenSettingsPage(SettingsTarget(SettingsDestination.PROFILES)) },
            onDismiss = { open = false },
            onOpenSettings = onOpenSettings.takeIf { withSettings },
            youtubeAccount =
                YouTubeAccountSheetActions(
                    session = youtubeSession,
                    isSyncing = youtubeSyncing,
                    onAddAccount = { showAddYouTubeAccount = true },
                    onSyncNow = viewModel::syncYouTubeNow,
                    onOpenAccountSettings = {
                        onOpenSettingsPage(SettingsTarget(SettingsDestination.YOUTUBE_ACCOUNT))
                    },
                ),
        )
    }

    if (showAddYouTubeAccount) {
        FlowAlertDialog(
            onDismissRequest = { showAddYouTubeAccount = false },
            title = { Text(stringResource(R.string.yt_account_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(FlowSegmentedGap)) {
                    FlowNavRow(
                        title = stringResource(R.string.yt_account_sign_in_google),
                        supportingText = stringResource(R.string.yt_account_sign_in_google_summary),
                        leadingIcon = Icons.Outlined.AccountCircle,
                        showChevron = false,
                        shape = flowRowGroupShape(index = 0, count = 2),
                        onClick = {
                            showAddYouTubeAccount = false
                            launchActivitySafely(
                                launcher = webLoginLauncher,
                                intent = Intent(context, YouTubeLoginActivity::class.java),
                                context = context,
                                onFailure = viewModel::reportNotice,
                            )
                        },
                    )
                    FlowNavRow(
                        title = stringResource(R.string.yt_account_link_microg),
                        supportingText = stringResource(R.string.yt_account_link_microg_summary),
                        leadingIcon = Icons.Outlined.AccountCircle,
                        showChevron = false,
                        shape = flowRowGroupShape(index = 1, count = 2),
                        onClick = {
                            showAddYouTubeAccount = false
                            if (viewModel.isMicroGInstalled) {
                                launchActivitySafely(
                                    launcher = microGPickerLauncher,
                                    intent = MicroGAccountHelper.createAccountPickerIntent(),
                                    context = context,
                                    onFailure = viewModel::reportNotice,
                                )
                            } else {
                                showMicroGMissing = true
                            }
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddYouTubeAccount = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showMicroGMissing) {
        FlowAlertDialog(
            onDismissRequest = { showMicroGMissing = false },
            title = { Text(stringResource(R.string.yt_account_link_microg)) },
            text = { Text(stringResource(R.string.yt_account_microg_missing)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicroGMissing = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(MICROG_DOWNLOAD_URL)))
                        }
                    },
                ) { Text(stringResource(R.string.yt_account_microg_get)) }
            },
            dismissButton = {
                TextButton(onClick = { showMicroGMissing = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun ProfileSwitchSheet(
    profiles: List<Profile>,
    runningId: String,
    onSwitch: (String) -> Unit,
    onAdd: () -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    youtubeAccount: YouTubeAccountSheetActions? = null,
) {
    val context = LocalContext.current
    val atLimit = profiles.size >= ProfileRegistry.MAX_PROFILES
    QuickActionsSheet(onDismiss = onDismiss) { sheet ->
        FlowSectionHeader(text = stringResource(R.string.profiles_title))
        ProfileDropdown(
            profiles = profiles,
            runningId = runningId,
            onSwitch = { id ->
                sheet.close()
                onSwitch(id)
            },
        )
        Spacer(Modifier.height(GroupSpacing))
        QuickActionsGroup(
            title = null,
            rows =
                listOf(
                    QuickActionRow("profiles.add") { shape ->
                        FlowNavRow(
                            title = stringResource(R.string.profiles_add),
                            supportingText = stringResource(R.string.profiles_limit, ProfileRegistry.MAX_PROFILES).takeIf { atLimit },
                            onClick = {
                                sheet.close()
                                onAdd()
                            },
                            enabled = !atLimit,
                            showChevron = false,
                            leadingIcon = Icons.Outlined.PersonAdd,
                            shape = shape,
                        )
                    },
                    QuickActionRow("profiles.manage") { shape ->
                        FlowNavRow(
                            title = stringResource(R.string.profiles_manage),
                            onClick = {
                                sheet.close()
                                onManage()
                            },
                            leadingIcon = Icons.Outlined.ManageAccounts,
                            shape = shape,
                        )
                    },
                ),
        )
        if (youtubeAccount != null) {
            Spacer(Modifier.height(GroupSpacing))
            val ytSession = youtubeAccount.session
            val feedModeLabel =
                when (ytSession.feedMode) {
                    HomeFeedSourceMode.HYBRID -> stringResource(R.string.yt_account_feed_mode_hybrid)
                    HomeFeedSourceMode.FLOW_NEURO -> stringResource(R.string.yt_account_feed_mode_flow_neuro)
                    HomeFeedSourceMode.YOUTUBE_FEED -> stringResource(R.string.yt_account_feed_mode_youtube)
                }
            val accountRows =
                if (!ytSession.isSignedIn) {
                    listOf(
                        QuickActionRow("profiles.youtube.add") { shape ->
                            FlowNavRow(
                                title = stringResource(R.string.yt_account_add),
                                supportingText = stringResource(R.string.yt_account_add_summary),
                                onClick = {
                                    sheet.close()
                                    youtubeAccount.onAddAccount()
                                },
                                showChevron = false,
                                leadingIcon = Icons.Outlined.AccountCircle,
                                shape = shape,
                            )
                        },
                    )
                } else {
                    val titleLabel = ytSession.displayLabel.ifBlank { stringResource(R.string.yt_account_title) }
                    val subtitle =
                        listOfNotNull(
                            ytSession.accountEmail?.takeIf { it != titleLabel },
                            feedModeLabel,
                        ).joinToString(" · ")
                    listOf(
                        QuickActionRow("profiles.youtube.status") { shape ->
                            FlowNavRow(
                                title = titleLabel,
                                supportingText = subtitle,
                                onClick = {
                                    sheet.close()
                                    youtubeAccount.onOpenAccountSettings()
                                },
                                leadingIcon = Icons.Outlined.AccountCircle,
                                shape = shape,
                            )
                        },
                        QuickActionRow("profiles.youtube.sync") { shape ->
                            FlowNavRow(
                                title =
                                    stringResource(
                                        if (youtubeAccount.isSyncing) R.string.yt_account_syncing else R.string.yt_account_sync_now,
                                    ),
                                supportingText = ytSession.lastSyncSummary?.takeIf { it.isNotBlank() },
                                enabled = !youtubeAccount.isSyncing,
                                showChevron = false,
                                onClick = {
                                    youtubeAccount.onSyncNow()
                                },
                                leadingIcon = Icons.Outlined.Sync,
                                shape = shape,
                            )
                        },
                        QuickActionRow("profiles.youtube.settings") { shape ->
                            FlowNavRow(
                                title = stringResource(R.string.yt_account_manage),
                                onClick = {
                                    sheet.close()
                                    youtubeAccount.onOpenAccountSettings()
                                },
                                leadingIcon = Icons.Outlined.Tune,
                                shape = shape,
                            )
                        },
                    )
                }
            QuickActionsGroup(
                title = stringResource(R.string.yt_account_title),
                rows = accountRows,
            )
        }
        if (onOpenSettings != null) {
            Spacer(Modifier.height(GroupSpacing))
            QuickActionsGroup(
                title = null,
                rows =
                    listOf(
                        QuickActionRow("profiles.settings") { shape ->
                            FlowNavRow(
                                title = stringResource(R.string.settings),
                                onClick = {
                                    sheet.close()
                                    onOpenSettings()
                                },
                                leadingIcon = Icons.Outlined.Settings,
                                shape = shape,
                            )
                        },
                    ),
            )
        }
        Text(
            text = stringResource(R.string.profiles_sheet_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(FooterPadding),
        )
    }
}

/**
 * The profile in use, with the others folded beneath it: one card until it is opened, so the sheet stays short
 * however many profiles there are. With a single profile there is nothing to open, and no arrow.
 */
@Composable
private fun ProfileDropdown(
    profiles: List<Profile>,
    runningId: String,
    onSwitch: (String) -> Unit,
) {
    val context = LocalContext.current
    val running = profiles.firstOrNull { it.id == runningId } ?: return
    val others = profiles.filterNot { it.id == runningId }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    // The first card joins the rows below only while they are on screen, including while they fold away.
    val joined = visibility.currentState || visibility.targetState
    val sizeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<IntSize>()
    val fadeSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    FlowRowGroup {
        Column {
            FlowNavRow(
                title = running.displayName(context),
                supportingText = stringResource(R.string.profiles_in_use),
                onClick = { if (others.isNotEmpty()) expanded = !expanded },
                selected = true,
                showChevron = false,
                leadingContent = { ProfileAvatar(running) },
                trailingContent =
                    if (others.isEmpty()) {
                        null
                    } else {
                        {
                            Icon(
                                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription =
                                    stringResource(
                                        if (expanded) R.string.profiles_hide_others else R.string.profiles_show_others,
                                    ),
                            )
                        }
                    },
                shape = flowRowGroupShape(index = 0, count = if (joined) profiles.size else 1),
            )
            AnimatedVisibility(
                visibleState = visibility,
                enter = expandVertically(sizeSpec) + fadeIn(fadeSpec),
                exit = shrinkVertically(sizeSpec) + fadeOut(fadeSpec),
            ) {
                Column(
                    modifier = Modifier.padding(top = FlowSegmentedGap),
                    verticalArrangement = Arrangement.spacedBy(FlowSegmentedGap),
                ) {
                    others.forEachIndexed { index, profile ->
                        FlowNavRow(
                            title = profile.displayName(context),
                            onClick = { onSwitch(profile.id) },
                            showChevron = false,
                            leadingContent = { ProfileAvatar(profile) },
                            shape = flowRowGroupShape(index = index + 1, count = profiles.size),
                        )
                    }
                }
            }
        }
    }
}
