package io.github.aedev.flow.data.account

import kotlinx.serialization.Serializable

@Serializable
data class YouTubeAccountSession(
    val cookie: String? = null,
    val dataSyncId: String? = null,
    val visitorData: String? = null,
    val microgAccountName: String? = null,
    val microgAccountType: String? = null,
    val oauthAccessToken: String? = null,
    val accountName: String? = null,
    val accountEmail: String? = null,
    val channelHandle: String? = null,
    val avatarUrl: String? = null,
    val feedMode: HomeFeedSourceMode = HomeFeedSourceMode.HYBRID,
    val syncSubscriptions: Boolean = true,
    val syncHistory: Boolean = true,
    val syncLikesAndPlaylists: Boolean = true,
    val twoWayActions: Boolean = true,
    val learnFromSyncedHistory: Boolean = true,
    val lastSyncedAt: Long = 0L,
    val lastSyncSummary: String? = null,
    val lastSyncError: String? = null,
) {
    val hasWebSession: Boolean
        get() = hasAuthCookie(cookie)

    val hasMicrogAccount: Boolean
        get() = !microgAccountName.isNullOrBlank()

    val isSignedIn: Boolean
        get() = hasWebSession || !oauthAccessToken.isNullOrBlank()

    val displayLabel: String
        get() =
            accountName?.takeIf { it.isNotBlank() }
                ?: accountEmail?.takeIf { it.isNotBlank() }
                ?: microgAccountName?.takeIf { it.isNotBlank() }
                ?: channelHandle?.takeIf { it.isNotBlank() }
                ?: ""

    companion object {
        private val AUTH_COOKIE_NAMES = setOf("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")

        fun hasAuthCookie(cookieHeader: String?): Boolean {
            if (cookieHeader.isNullOrBlank()) return false
            return cookieHeader
                .split(';')
                .asSequence()
                .map { it.trim() }
                .any { part ->
                    val name = part.substringBefore('=', "").trim()
                    val value = part.substringAfter('=', "").trim()
                    name in AUTH_COOKIE_NAMES && value.isNotEmpty()
                }
        }
    }
}
