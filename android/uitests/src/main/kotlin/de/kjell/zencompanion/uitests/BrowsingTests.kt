package de.kjell.zencompanion.uitests

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The ways through the app everyone takes, as `BrowsingUITests` on iOS. */
@RunWith(AndroidJUnit4::class)
class BrowsingTests : BrowserTest() {
    /**
     * A typed address replaces the page, Back leads to it again, and a tab
     * swiped away in the tab switcher returns from the archive.
     */
    @Test
    fun typingAnAddressGoingBackAndBringingAClosedTabBack() {
        launch()
        typeAddress("Page B", pages.c)
        seePage(pages.c)
        see("2 open pages")
        tap("Back")
        seePage(pages.b)

        openSwitcher(count = 2)
        val card = see("the card Page A", matches = card("Page A")).bounds
        device.swipe(card.centerX(), card.centerY(), device.displayWidth - 5, card.centerY(), 15)
        waitUntil("Page A closes") { find(card("Page A")) == null }
        tap("Archive")
        tap("Page A in the archive") { it.has("Page A") }
        seePage(pages.a)
        see("2 open pages")
    }

    /** The first launch leads through the onboarding, without an account, into a browser that takes an address. */
    @Test
    fun theFirstLaunchLeadsIntoTheBrowser() {
        shell("pm clear $APP")
        start()
        tap("Let’s go")
        // Every page has one of these ways on; the last one ends it.
        val onward = listOf("Skip", "Not now", "Continue")
        for (page in 0 until 10) {
            waitUntil("a way on") { shows("Start browsing") || onward.any(::shows) }
            if (shows("Start browsing")) break
            val here = screen()
            tap(onward.first(::shows))
            waitUntil("the next page") { screen() != here }
        }
        tap("Start browsing")
        seeNoMore("Start browsing")
        if (showsWithin(3, "Back to browser")) tap("Back to browser")
        tap("New Page")
        see("the address editor") { it.isField }
        type(pages.a)
        device.pressEnter()
        seePage(pages.a)
    }

    /** A page is found in and bookmarked, and the bookmark and the history lead back to it. */
    @Test
    fun findingBookmarkingAndTheHistory() {
        launch()
        openPageMenu()
        tap("Find")
        see("the word to find") { it.isField }
        type("local")
        // Now and then the engine finds the word without counting; the next step counts again.
        if (!showsWithin(5, "1/1")) tap("Next")
        see("1/1")
        // The keyboard has a Done of its own.
        tap("the search's Done") { it.isNamed("Done") && it.bounds.top < device.displayHeight / 2 }

        openPageMenu()
        tap("Save")
        if (showsWithin(3, "Add to Bookmarks")) tap("Add to Bookmarks")
        tap("Save")
        seeNoMore("Save")

        openSwitcher(count = 2)
        tap("Show spaces")
        tap("Bookmarks")
        tap("the bookmark") { it.isNamed("Page B") }
        seePage(pages.b)

        // The bookmark opened in a tab of its own.
        openSwitcher(count = 3)
        openHistoryFromSwitcher()
        tap("the visit") { it.has("127.0.0.1:${pages.port}/a") || it.isNamed("Page A") }
        seePage(pages.a)
    }

    /** A private tab loads its page, is covered in the tab switcher and leaves nothing in the history. */
    @Test
    fun aPrivateTabLeavesNothingInTheHistory() {
        launch()
        openSwitcher(count = 2)
        tap("New Page")
        tap("Private") { it.startsWith("Private. ") }
        see("You’re browsing privately")
        type(pages.c)
        device.pressEnter()
        seePage(pages.c)

        openSwitcher(count = 3)
        see("the covered card", matches = card("Private Tab"))
        assertFalse("The card does not name the page", shows("Page C"))
        openHistoryFromSwitcher()
        see("Page B")
        assertFalse("The private page is not in the history", shows("Page C"))
    }

    /** The tabs and a changed setting are still there after the app was ended. */
    @Test
    fun tabsAndSettingsSurviveARestart() {
        launch()
        openSwitcher(count = 2)
        openTabSettings()
        assertTrue(see("Grid").isOn)
        tap("App Switcher")
        waitUntil("App Switcher is chosen") { see("App Switcher").isOn }
        // Without a stored choice it would be the App Switcher again.
        tap("Grid")
        waitUntil("Grid is chosen") { see("Grid").isOn && !see("App Switcher").isOn }

        restart()
        see("Settings", seconds = 60)
        see("Page A") { it.startsWith("Page A") }
        openTabSettings()
        waitUntil("The choice was kept") { see("Grid").isOn }
        device.pressBack()
        device.pressBack()
        openCard("Page B")
        seePage(pages.b, seconds = 40)
    }

    /** A page's questions reach the reader, and an address without a server shows the error until another one is opened. */
    @Test
    fun aPagesQuestionsADownloadAndAnError() {
        launch(pages.d)
        tap("Ask")
        see("Really?")
        tap("OK")
        see("answer true")

        tap("Get the file")
        see("Download notes.bin?")
        tap("Cancel")
        seeNoMore("Download notes.bin?")
        see("Ask")

        val gone = LocalPages().apply { stop() }
        typeAddress("Page D", gone.a)
        see("127.0.0.1 isn't responding", seconds = 40)
        device.pressBack()
        see("Ask")
        assertFalse(shows("127.0.0.1 isn't responding"))
    }

    private fun openTabSettings() {
        tap("Settings")
        tap("Tabs")
        see("App Switcher")
    }

    private fun openHistoryFromSwitcher() {
        tap("Archive")
        tap("History")
        see("Search history")
    }
}
