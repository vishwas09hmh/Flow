package io.github.aedev.flow.data.account

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAccountSessionTest {
    @Test
    fun `hasAuthCookie detects SAPISID and 3PAPISID cookies`() {
        assertTrue(YouTubeAccountSession.hasAuthCookie("PREF=f1; SAPISID=abc/123; SID=xyz"))
        assertTrue(YouTubeAccountSession.hasAuthCookie("__Secure-3PAPISID=tok; SIDCC=123"))
        assertFalse(YouTubeAccountSession.hasAuthCookie("VISITOR_INFO1_LIVE=xyz; PREF=f1"))
        assertFalse(YouTubeAccountSession.hasAuthCookie(null))
        assertFalse(YouTubeAccountSession.hasAuthCookie("   "))
    }

    @Test
    fun `default feed mode for new session is HYBRID with sync enabled`() {
        val session = YouTubeAccountSession()
        assertEquals(HomeFeedSourceMode.HYBRID, session.feedMode)
        assertTrue(session.syncSubscriptions)
        assertTrue(session.syncHistory)
        assertTrue(session.syncLikesAndPlaylists)
        assertTrue(session.twoWayActions)
        assertFalse(session.isSignedIn)
    }

    @Test
    fun `isSignedIn accepts either web cookie or MicroG account`() {
        val webOnly = YouTubeAccountSession(cookie = "SAPISID=secret; SID=1")
        assertTrue(webOnly.hasWebSession)
        assertTrue(webOnly.isSignedIn)

        val microgOnly =
            YouTubeAccountSession(
                microgAccountName = "user@gmail.com",
                microgAccountType = "app.revanced",
                oauthAccessToken = "ya29.token",
            )
        assertTrue(microgOnly.hasMicrogAccount)
        assertTrue(microgOnly.isSignedIn)

        val pendingMicrog =
            YouTubeAccountSession(
                microgAccountName = "user@gmail.com",
                microgAccountType = "app.revanced",
                oauthAccessToken = null,
            )
        assertTrue(pendingMicrog.hasMicrogAccount)
        assertFalse(pendingMicrog.isSignedIn)
    }
}
