package de.kjell.zencompanion.uitests

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Features that get in each other's way, as `InterplayUITests` on iOS: most of what broke, broke between two of them. */
@RunWith(AndroidJUnit4::class)
class InterplayTests : BrowserTest() {
    /** Zoom and desktop site belong to one tab, and a restart keeps them. */
    @Test
    fun zoomAndDesktopSiteStayWithTheirTab() {
        launch()
        see("mobile site")
        openPageMenu()
        tap("Zoom in")
        see("Reset page zoom")
        flip("Request Desktop Site")
        closePageMenu()
        see("desktop site")

        openSwitcher(count = 2)
        openCard("Page A")
        openPageMenu()
        see("100%")
        assertFalse("The other tab is still the phone's site", isOn("Request Desktop Site"))
        closePageMenu()

        restart()
        openCard("Page B")
        see("desktop site", seconds = 40)
        openPageMenu()
        assertTrue(isOn("Request Desktop Site"))
        tap("Reset page zoom")
        see("100%")
    }

    /** Whatever the menu opens comes up, and afterwards the bar and the menu work again. */
    @Test
    fun theMenuGivesWayToWhatItOpens() {
        launch(pages.e)
        openPageMenu()
        tap("Downloads")
        see("No downloads yet. Files you download appear here.")
        device.pressBack()
        if (!showsWithin(3, "More")) device.pressBack()

        openPageMenu()
        tap("Reader")
        seeNoMore("Downloads")
        see("the article in the reader") { it.startsWith("Paragraph 1 ") }
        waitUntil("The reader leaves the navigation out") { !shows("Page navigation") }
        openPageMenu()
        tap("Reader")
        seeNoMore("Downloads")
        seePage(pages.e)

        openPageMenu()
        closePageMenu()
        typeAddress("Page E", pages.c)
        seePage(pages.c)
        openPageMenu()
    }

    /** Blocking turned off for a site is off in its other tab too, and can be turned on again from there. */
    @Test
    fun aSitesSettingsHoldInItsOtherTab() {
        launch()
        openSiteSettings()
        assertTrue(isOn(BLOCKING))
        flip(BLOCKING)
        leaveMenu()
        seePage(pages.b)
        openSwitcher(count = 2)
        openCard("Page A")
        openSiteSettings()
        assertFalse("Same site, same setting", isOn(BLOCKING))
        flip(BLOCKING)
    }

    /** In a split the menu acts on the half in use, and each page keeps its zoom when the two part. */
    @Test
    fun inASplitTheMenuActsOnTheHalfInUse() {
        launch()
        openPageMenu()
        tap("Split View")
        tap("the other page") { it.startsWith("Page A") }
        see("Split handle")
        seePage(pages.a)
        seePage(pages.b)

        // The page that joined is the one in use.
        openPageMenu()
        tap("Zoom in")
        see("Reset page zoom")
        closePageMenu()
        tap("Bottom page local content")
        openPageMenu()
        see("100%")
        // Beside the upper page the menu is short.
        if (!shows("Separate Tabs")) swipe(0.5, 0.3, 0.5, 0.05)
        tap("Separate Tabs")
        seeNoMore("Split handle")
        openSwitcher(count = 2)
        openCard("Page A")
        openPageMenu()
        see("Reset page zoom")
    }

    /** "Keep Tab Open" holds against Close All. */
    @Test
    fun closeAllLeavesATabThatIsKeptOpen() {
        launch()
        openPageMenu()
        tap("Keep Tab Open")
        // Keep Tab Open dismisses the menu. Back during its exit animation
        // can reach the page underneath and open the switcher prematurely.
        seeNoMore("Downloads")
        openSwitcher(count = 2)
        device.waitForIdle(3_000)
        hold("Archive") { it.isNamed("Archive") }
        tap("Close All")
        see("Close all pages?")
        tap("Close All")
        waitUntil("Page A closes") { find(card("Page A")) == null }
        openCard("Page B")
        seePage(pages.b)
        see("1 open page")
    }

    /** A link from another app is shown, whatever is open, and what was typed into a page is still there afterwards. */
    @Test
    fun aLinkArrivesOverWhateverIsOpen() {
        launch()
        tap("Bottom input")
        SystemClock.sleep(1_000)
        type("written")
        see("written")
        arrive("over-keyboard", count = 3)
        // Now, while the page is awake: with more tabs open it is put to sleep.
        openSwitcher(count = 3)
        openCard("Page B")
        see("written")

        openPageMenu()
        arrive("over-menu", count = 4)

        tap("the address") { it.startsWith("Page C") && it.bounds.top > device.displayHeight * 0.8 }
        see("the address editor") { it.isField }
        arrive("over-editor", count = 5)

        openSwitcher(count = 5)
        arrive("over-switcher", count = 6)

        openSwitcher(count = 6)
        tap("Settings")
        see("Tabs")
        arrive("over-settings", count = 7)

        openSwitcher(count = 7)
        openCard("Page B")
        seePage(pages.b)
    }

    /** Turned sideways and back, and left for the home screen, the menu, a half-typed address and the switcher stay. */
    @Test
    fun turningAndLeavingKeepWhatIsOpen() {
        launch()
        openPageMenu()
        turnThereAndBack()
        see("Downloads")
        leaveAndReturn()
        tap("Zoom in")
        see("Reset page zoom")
        closePageMenu()

        tap("the address") { it.startsWith("Page B") && it.bounds.top > device.displayHeight * 0.8 }
        see("the address editor") { it.isField }
        SystemClock.sleep(500)
        type("typed")
        turnThereAndBack()
        see("the half-typed address") { it.isField && it.text == "typed" }
        device.pressBack()
        if (!showsWithin(3, "2 open pages")) device.pressBack()

        openSwitcher(count = 2)
        turnThereAndBack()
        leaveAndReturn()
        openCard("Page A")
        seePage(pages.a)
    }

    /** A private tab and a group come back after a restart, each as it was. */
    @Test
    fun aGroupAndAPrivateTabSurviveARestart() {
        launch()
        openSwitcher(count = 2)
        hold("the card Page A", card("Page A"))
        tap("Add to group")
        tap("New Group")
        see("the group", matches = card("New Group"))
        tap("New Page")
        tap("Private") { it.startsWith("Private. ") }
        see("You’re browsing privately")
        type(pages.c)
        device.pressEnter()
        seePage(pages.c)

        restart()
        see("the group", seconds = 60, matches = card("New Group"))
        see("the private tab", matches = card("Private Tab"))
        assertFalse("The switcher does not name the private page", shows("Page C"))
        openCard("Private Tab")
        seePage(pages.c, seconds = 40)
    }

    /** A server that is gone leaves the error, the other tab is untouched, and Reload brings the page back. */
    @Test
    fun aFailedPageComesBackWithReload() {
        launch()
        pages.stop()
        tap("Reload")
        see(FAILED, seconds = 40)
        openSwitcher(count = 2)
        openCard("Page A")
        seePage(pages.a)
        openSwitcher(count = 2)
        openCard("Page B")
        see(FAILED)
        pages.startAgain()
        tap("Reload")
        seePage(pages.b)
        assertFalse(shows(FAILED))
    }

    private fun openSiteSettings() {
        openPageMenu()
        tap("Site Settings")
        see(BLOCKING)
    }

    private fun leaveMenu() {
        device.pressBack()
        if (!showsWithin(2, "More") || shows("Downloads")) closePageMenu()
    }

    private fun isOn(name: String): Boolean = see(name) { it.has(name) }.isOn

    private fun flip(name: String) {
        val before = isOn(name)
        tap(name) { it.has(name) }
        waitUntil("$name switches") { find { it.has(name) }?.isOn == !before }
    }

    /** Another app hands over Page C, at an address not open yet. */
    private fun arrive(name: String, count: Int) {
        open("${pages.c}?$name")
        see("$count open pages")
        seePage(pages.c)
        see("?$name")
    }

    private fun turnThereAndBack() {
        device.setOrientationLeft()
        SystemClock.sleep(1_500)
        device.setOrientationNatural()
        SystemClock.sleep(1_500)
    }

    private fun leaveAndReturn() {
        device.pressHome()
        SystemClock.sleep(1_000)
        shell("am start -n $APP/$ACTIVITY")
        waitUntil("The app is back") { nodes().isNotEmpty() }
    }

    private companion object {
        const val BLOCKING = "Block Ads and Trackers"
        const val FAILED = "127.0.0.1 isn't responding. The site may be down or slow right now."
    }
}
