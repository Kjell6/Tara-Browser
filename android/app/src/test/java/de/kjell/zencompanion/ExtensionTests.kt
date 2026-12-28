package de.kjell.zencompanion

import de.kjell.zencompanion.engine.Extension
import de.kjell.zencompanion.engine.ExtensionFailure
import de.kjell.zencompanion.engine.ExtensionPermissions
import de.kjell.zencompanion.engine.ExtensionStore
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.SiteAccess
import de.kjell.zencompanion.engine.localPath
import de.kjell.zencompanion.engine.orNull
import de.kjell.zencompanion.ui.screens.isWebScheme
import de.kjell.zencompanion.ui.screens.formatBrowserInput
import de.kjell.zencompanion.ui.screens.incomingWebLink
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebExtension.DisabledFlags
import org.mozilla.geckoview.WebExtension.InstallException.ErrorCodes
import org.mozilla.geckoview.WebExtension.SignedStateFlags

class ExtensionTests {
    @Test
    fun `every way to write all websites counts as all of them`() {
        for (pattern in listOf("<all_urls>", "*://*/*", "http://*/*", "https://*/*", "*://*/path/*")) {
            assertTrue(pattern, SiteAccess.of(listOf(pattern, "https://example.com/*")).everySite)
        }
    }

    @Test
    fun `one host over several schemes and paths is one site`() {
        val access = SiteAccess.of(
            listOf("http://example.com/*", "https://example.com/a/*", "*://*.Example.com/*", "https://b.test:8443/*"),
        )
        assertFalse(access.everySite)
        assertEquals(
            listOf(SiteAccess.Site("b.test", withSubdomains = false), SiteAccess.Site("example.com", withSubdomains = true)),
            access.sites,
        )
    }

    @Test
    fun `a pattern under a wildcard top is never taken for less than it is`() {
        // Not a host of its own, but not every website either.
        assertEquals("com", SiteAccess.of(listOf("*://*.com/*")).sites.single().host)
        assertTrue(SiteAccess.of(listOf("*://*.com/*")).sites.single().withSubdomains)
    }

    @Test
    fun `patterns that reach no website say nothing about websites`() {
        assertTrue(SiteAccess.of(listOf("file:///*", "moz-extension://*/*", "nonsense")).isEmpty)
        assertTrue(SiteAccess.of(emptyList()).isEmpty)
    }

    @Test
    fun `only the store itself is the store`() {
        assertTrue(ExtensionStore.isFrom("https://addons.mozilla.org/firefox/downloads/file/1/a.xpi"))
        assertTrue(ExtensionStore.isFrom("https://addons.mozilla.org:443/a.xpi"))
        for (address in listOf(
            null,
            "",
            "http://addons.mozilla.org/a.xpi",
            "https://addons.mozilla.org.evil.test/a.xpi",
            "https://evil.test/addons.mozilla.org/a.xpi",
            "https://addons.mozilla.org@evil.test/a.xpi",
            "https://me@addons.mozilla.org/a.xpi",
            "https://addons.mozilla.org:8443/a.xpi",
            "https://addons-dev.allizom.org/a.xpi",
            "file:///sdcard/a.xpi",
            "not an address",
        )) {
            assertFalse("$address", ExtensionStore.isFrom(address))
        }
    }

    @Test
    fun `a no from the reader is no failure`() {
        assertNull(ExtensionFailure.of(ErrorCodes.ERROR_USER_CANCELED))
        assertNull(ExtensionFailure.of(ErrorCodes.ERROR_POSTPONED))
        assertEquals(ExtensionFailure.OFFLINE, ExtensionFailure.of(ErrorCodes.ERROR_NETWORK_FAILURE))
        assertEquals(ExtensionFailure.UNSIGNED, ExtensionFailure.of(ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED))
        assertEquals(ExtensionFailure.BLOCKED, ExtensionFailure.of(ErrorCodes.ERROR_BLOCKLISTED))
        assertEquals(ExtensionFailure.OTHER, ExtensionFailure.of(12345))
    }

    @Test
    fun `an IPv6 host stays whole, with a port or without`() {
        for (pattern in listOf("https://[::1]/*", "https://[::1]:8443/*")) {
            assertEquals(listOf(SiteAccess.Site("[::1]", withSubdomains = false)), SiteAccess.of(listOf(pattern)).sites)
        }
    }

    private fun assertWords(what: String, text: Int?) = assertTrue(what, text != null && text != 0)

    @Test
    fun `what Mozilla blocked cannot be switched on again`() {
        assertTrue(Extension.canTurnOn(DisabledFlags.USER))
        assertNull(Extension.offReason(DisabledFlags.USER))
        // Restricted, not blocked: the reader may still decide for it.
        assertTrue(Extension.canTurnOn(DisabledFlags.USER or DisabledFlags.SOFT_BLOCKLIST))
        assertWords("restricted", Extension.offReason(DisabledFlags.SOFT_BLOCKLIST))
        for (flag in listOf(DisabledFlags.BLOCKLIST, DisabledFlags.SIGNATURE, DisabledFlags.APP_VERSION)) {
            assertFalse(Extension.canTurnOn(DisabledFlags.USER or flag))
            assertWords("flag $flag", Extension.offReason(DisabledFlags.USER or flag))
        }
    }

    @Test
    fun `an extension counts as on only while it runs`() {
        // The engine names an address for its pages only when it has started it.
        assertTrue(Extension.isRunning("moz-extension://1/"))
        assertFalse(Extension.isRunning(""))
        assertFalse(Extension.isRunning(null))
    }

    @Test
    fun `one that should run and does not says so, but only then`() {
        assertWords("not started", Extension.offReason(0, enabled = true, running = false))
        assertNull(Extension.offReason(0, enabled = true, running = true))
        assertNull(Extension.offReason(DisabledFlags.USER, enabled = false, running = false))
        // It can be turned on again, and another reason comes first.
        assertTrue(Extension.canTurnOn(0))
        assertEquals(
            Extension.offReason(DisabledFlags.BLOCKLIST),
            Extension.offReason(DisabledFlags.BLOCKLIST, enabled = true, running = false),
        )
    }

    @Test
    fun `only a file of the reader's own is a local one`() {
        assertTrue(Extension.isLocal("file:///data/user/0/app/cache/uploads/1/a.xpi"))
        assertFalse(Extension.isLocal("https://addons.mozilla.org/firefox/downloads/file/1/a.xpi"))
        assertFalse(Extension.isLocal(null))
    }

    @Test
    fun `a chosen file is known again however its address is written`() {
        assertEquals("/a b/ü'(1).xpi", localPath("file:///a%20b/%C3%BC'(1).xpi"))
        assertEquals("/a b/ü'(1).xpi", localPath("file:///a%20b/%c3%bc%27%281%29.xpi"))
        for (address in listOf(null, "", "https://example.com/a.xpi", "file://host/a.xpi", "not an address")) {
            assertNull("$address", localPath(address))
        }
    }

    @Test
    fun `only Mozilla's signature counts as signed`() {
        for (state in listOf(-2, SignedStateFlags.UNKNOWN, SignedStateFlags.MISSING)) assertTrue(Extension.isUnsigned(state))
        for (state in listOf(SignedStateFlags.PRELIMINARY, SignedStateFlags.SIGNED)) assertFalse(Extension.isUnsigned(state))
    }

    @Test
    fun `permissions worth a question have words`() {
        for (permission in listOf("activeTab", "tabs", "webNavigation", "clipboardRead", "userScripts", "proxy", "nativeMessaging")) {
            assertWords(permission, ExtensionPermissions.textOf(permission))
        }
        assertNull(ExtensionPermissions.textOf("storage"))
    }

    @Test
    fun `an extension's page loads in a tab but no other app can ask for one`() {
        assertTrue(isWebScheme("moz-extension"))
        assertEquals("moz-extension://1/options.html", formatBrowserInput("moz-extension://1/options.html"))
        assertTrue(Extensions.isExtensionPage("moz-extension://1/options.html"))
        assertFalse(Extensions.isExtensionPage("https://example.com/?u=moz-extension://1/"))
        assertNull(
            incomingWebLink("android.intent.action.VIEW", "moz-extension", "moz-extension://1/options.html"),
        )
    }

    @Test
    fun `a listing another one replaced says nothing about the extensions`() = runBlocking {
        // It once counted as "no extensions", and private tabs were no longer kept apart.
        var went = false
        val listing = launch(start = CoroutineStart.UNDISPATCHED) {
            orNull { awaitCancellation() }
            went = true
        }
        listing.cancelAndJoin()
        assertFalse(went)
        assertNull(orNull<String> { error("no answer") })
        assertEquals("all", orNull { "all" })
    }
}
