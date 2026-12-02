package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object YouTubeAccountIndex {
    private val page = SettingsDestination.YOUTUBE_ACCOUNT

    val accountStatus =
        SettingEntry(
            key = "youtube_account.status",
            title = R.string.yt_account_title,
            summary = R.string.yt_account_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val signInGoogle =
        SettingEntry(
            key = "youtube_account.sign_in_google",
            title = R.string.yt_account_sign_in_google,
            summary = R.string.yt_account_sign_in_google_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val linkMicroG =
        SettingEntry(
            key = "youtube_account.link_microg",
            title = R.string.yt_account_link_microg,
            summary = R.string.yt_account_link_microg_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val syncNow =
        SettingEntry(
            key = "youtube_account.sync_now",
            title = R.string.yt_account_sync_now,
            keywords = R.string.yt_account_keywords,
            section = R.string.yt_account_sync_header,
            destination = page,
        )
    val syncSubscriptions =
        SettingEntry(
            key = "youtube_account.sync_subs",
            title = R.string.yt_account_sync_subs,
            summary = R.string.yt_account_sync_subs_summary,
            keywords = R.string.yt_account_keywords,
            section = R.string.yt_account_sync_header,
            destination = page,
        )
    val syncHistory =
        SettingEntry(
            key = "youtube_account.sync_history",
            title = R.string.yt_account_sync_history,
            summary = R.string.yt_account_sync_history_summary,
            keywords = R.string.yt_account_keywords,
            section = R.string.yt_account_sync_header,
            destination = page,
        )
    val syncLikes =
        SettingEntry(
            key = "youtube_account.sync_likes",
            title = R.string.yt_account_sync_likes,
            summary = R.string.yt_account_sync_likes_summary,
            keywords = R.string.yt_account_keywords,
            section = R.string.yt_account_sync_header,
            destination = page,
        )
    val twoWayActions =
        SettingEntry(
            key = "youtube_account.two_way",
            title = R.string.yt_account_two_way,
            summary = R.string.yt_account_two_way_summary,
            keywords = R.string.yt_account_keywords,
            section = R.string.yt_account_sync_header,
            destination = page,
        )
    val feedMode =
        SettingEntry(
            key = "youtube_account.feed_mode",
            title = R.string.yt_account_feed_mode_title,
            summary = R.string.yt_account_feed_mode_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val learnFromSyncedHistory =
        SettingEntry(
            key = "youtube_account.learn_history",
            title = R.string.yt_account_learn_history,
            summary = R.string.yt_account_learn_history_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val tasteShortcut =
        SettingEntry(
            key = "youtube_account.taste_shortcut",
            title = R.string.yt_account_taste_shortcut,
            summary = R.string.yt_account_taste_shortcut_summary,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )
    val signOut =
        SettingEntry(
            key = "youtube_account.sign_out",
            title = R.string.yt_account_sign_out,
            keywords = R.string.yt_account_keywords,
            destination = page,
        )

    val all =
        listOf(
            accountStatus,
            signInGoogle,
            linkMicroG,
            syncNow,
            syncSubscriptions,
            syncHistory,
            syncLikes,
            twoWayActions,
            feedMode,
            learnFromSyncedHistory,
            tasteShortcut,
            signOut,
        )
}
