package de.kjell.zencompanion

import de.kjell.zencompanion.ui.screens.BrowserErrorExit
import de.kjell.zencompanion.ui.screens.BrowserPageError
import de.kjell.zencompanion.ui.screens.browserErrorExit
import de.kjell.zencompanion.ui.screens.pageErrorFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebRequestError

class BrowserPageErrorTests {
    @Test
    fun aLookupFailureIsOfflineOnlyWithoutANetwork() {
        val lookup = WebRequestError.ERROR_UNKNOWN_HOST
        assertEquals(BrowserPageError.HOST_NOT_FOUND, pageErrorFor(lookup, isOnline = true))
        assertEquals(BrowserPageError.OFFLINE, pageErrorFor(lookup, isOnline = false))
    }

    @Test
    fun connectionFailuresMapToNotRespondingOrOffline() {
        for (code in listOf(WebRequestError.ERROR_CONNECTION_REFUSED, WebRequestError.ERROR_NET_TIMEOUT)) {
            assertEquals(BrowserPageError.NOT_RESPONDING, pageErrorFor(code, isOnline = true))
            assertEquals(BrowserPageError.OFFLINE, pageErrorFor(code, isOnline = false))
        }
        assertEquals(
            BrowserPageError.OFFLINE,
            pageErrorFor(WebRequestError.ERROR_OFFLINE, isOnline = true),
        )
    }

    @Test
    fun aFailedHandshakeIsInsecure() {
        assertEquals(BrowserPageError.INSECURE, pageErrorFor(WebRequestError.ERROR_SECURITY_SSL, isOnline = true))
    }

    @Test
    fun anUpgradedLoadWithoutHttpsHasItsOwnPanel() {
        for (code in listOf(
            WebRequestError.ERROR_CONNECTION_REFUSED,
            WebRequestError.ERROR_NET_TIMEOUT,
            WebRequestError.ERROR_SECURITY_SSL,
        )) {
            assertEquals(
                BrowserPageError.HTTPS_UNAVAILABLE,
                pageErrorFor(code, isOnline = true, upgraded = true),
            )
        }
    }

    @Test
    fun anUpgradedLoadKeepsTheUsualPanelForEverythingElse() {
        val lookup = WebRequestError.ERROR_UNKNOWN_HOST
        assertEquals(
            BrowserPageError.HOST_NOT_FOUND,
            pageErrorFor(lookup, isOnline = true, upgraded = true),
        )
        assertEquals(
            BrowserPageError.OFFLINE,
            pageErrorFor(WebRequestError.ERROR_CONNECTION_REFUSED, isOnline = false, upgraded = true),
        )
        assertEquals(
            BrowserPageError.OFFLINE,
            pageErrorFor(WebRequestError.ERROR_OFFLINE, isOnline = true, upgraded = true),
        )
    }

    @Test
    fun anAddressForAnotherAppHasNoPanel() {
        assertNull(pageErrorFor(WebRequestError.ERROR_UNKNOWN_PROTOCOL, isOnline = true))
    }

    @Test
    fun everyOtherFailureHasAPanelBecauseTheEngineShowsNone() {
        assertEquals(BrowserPageError.NOT_RESPONDING, pageErrorFor(WebRequestError.ERROR_CORRUPTED_CONTENT, isOnline = true))
        assertEquals(BrowserPageError.INSECURE, pageErrorFor(WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI, isOnline = true))
    }

    @Test
    fun goBackShowsThePageUnderneathWhenTheLoadNeverReplacedIt() {
        // A cancelled certificate error leaves the page on the previous page.
        val failed = "https://expired.badssl.com/"
        assertEquals(BrowserErrorExit.REVEAL, browserErrorExit("https://example.com/", failed, canGoBack = true))
        assertEquals(BrowserErrorExit.GO_BACK, browserErrorExit(failed, failed, canGoBack = true))
        assertEquals(BrowserErrorExit.DISMISS, browserErrorExit(failed, failed, canGoBack = false))
        assertEquals(BrowserErrorExit.DISMISS, browserErrorExit(null, failed, canGoBack = false))
    }
}
