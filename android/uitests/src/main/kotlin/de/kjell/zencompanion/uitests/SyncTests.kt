package de.kjell.zencompanion.uitests

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.kjell.zencompanion.uitests.SyncServer.Companion.json
import de.kjell.zencompanion.uitests.SyncServer.Trouble
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The app and the computer through the sync, with Mozilla's servers played by
 * [SyncServer], as `SyncUITests` on iOS. Signing in itself needs a real
 * account and stays a check by hand.
 */
@RunWith(AndroidJUnit4::class)
class SyncTests : BrowserTest() {
    private lateinit var sync: SyncServer

    @Before
    fun signIn() {
        sync = SyncServer()
        support("sync", "${sync.port}")
        // Bookmarks go to the computer only.
        preferences("zen_prefs", "bookmarksZenEnabled" to true, "bookmarksCustomEnabled" to false)

        sync.putSpace("space-1", "Work", listOf("tab-plan", "folder-1"))
        sync.putSpace("space-2", "Home", listOf("tab-recipes"))
        sync.putTab("tab-plan", "Plan", pages.a, "space-1")
        sync.putTab("tab-article", "Article", pages.e, "space-1", folder = "folder-1")
        sync.putTab("tab-recipes", "Recipes", pages.c, "space-2")
        sync.putTab("tab-mail", "Mail", pages.d, space = null, essential = true)
        sync.put(
            "spaces", "folder-1", "kind" to "folder",
            "data" to json(
                "folderId" to "folder-1", "name" to "Reading", "workspaceUuid" to "space-1",
                "children" to JSONArray(listOf("tab-article")),
            ),
        )
        sync.put(
            "spaces", "layout", "kind" to "layout",
            "data" to json(
                "spaces" to JSONArray(listOf("space-1", "space-2")),
                "essentials" to json("default" to JSONArray(listOf("tab-mail"))),
            ),
        )
        sync.put(
            "bookmarks", "places",
            "type" to "folder", "title" to "root", "children" to JSONArray(listOf("mobile")), "dateAdded" to 0,
        )
        sync.put(
            "bookmarks", "mobile", "type" to "folder", "title" to "mobile", "parentid" to "places", "parentName" to "",
            "children" to JSONArray(listOf("b-old")), "dateAdded" to 10,
        )
        sync.put(
            "bookmarks", "b-old", "type" to "bookmark", "title" to "Old", "bmkUri" to pages.c, "parentid" to "mobile",
            "parentName" to "mobile", "dateAdded" to 20, "tags" to JSONArray(),
        )
    }

    @After
    fun stopSync() {
        if (::sync.isInitialized) sync.stop()
    }

    /** Spaces, a folder and an essential of the computer show, and a tap on one of its tabs opens the page. */
    @Test
    fun theComputersSpacesAppearAndOpen() {
        openSpaces()
        see("Mail")
        if (!shows("Article")) tap("the folder") { it.startsWith("Reading") }
        see("Article")
        tap("Home")
        // Both spaces are visible during the slide. Wait for the old one to leave.
        seeNoMore("Article")
        device.waitForIdle(3_000)
        tap("Recipes")
        seePage(pages.c)
    }

    /** A pinned page and a bookmark arrive. The computer saved a tab at the same moment, and that one stays too. */
    @Test
    fun aPinAndABookmarkArriveAtTheComputer() {
        launch()
        openPageMenu()
        see("Pin")
        sync.beforeNextWrite {
            putTab("tab-own", "Own", pages.e, "space-1")
            putSpace("space-1", "Work", listOf("tab-plan", "folder-1", "tab-own"))
        }
        tap("Pin")
        waitUntil("The pin arrives", seconds = 60) { pinned(pages.b) != null }
        val id = pinned(pages.b)!!.getString("id")
        waitUntil("The space lists the pin") { id in children("space-1") }
        assertEquals(setOf("tab-plan", "folder-1", "tab-own", id), children("space-1").toSet())
        assertEquals("kept", sync.record("spaces", "space-1")!!.getString("fromTheFuture"))
        assertEquals(listOf("tab-recipes"), children("space-2"))

        if (!shows("Downloads")) openPageMenu()
        tap("Save")
        if (showsWithin(3, "Add to Bookmarks")) tap("Add to Bookmarks")
        tap("Save")
        waitUntil("The bookmark arrives", seconds = 60) { bookmark(pages.b) != null }
        val saved = bookmark(pages.b)!!
        assertEquals("Page B", saved.getString("title"))
        val folder = sync.record("bookmarks", saved.getString("parentid"))!!
        assertTrue(saved.getString("id") in folder.getJSONArray("children").strings())
        assertNotNull("The older bookmark is still there", bookmark(pages.c))
    }

    /** The computer renames, adds and closes tabs: a pull on the list shows it. */
    @Test
    fun whatChangesOnTheComputerShowsAfterAPull() {
        openSpaces()
        sync.putTab("tab-new", "Fresh", pages.c, "space-1")
        sync.putSpace("space-1", "Work", listOf("tab-new", "folder-1"))
        sync.put("spaces", "tab-plan", "deleted" to true)
        pull()
        see("Fresh")
        seeNoMore("Plan")
    }

    /** While Mozilla's servers fail, what was read before stays, also through a restart. */
    @Test
    fun failingServersLoseNothing() {
        openSpaces()
        sync.set(Trouble.DOWN)
        pull()
        see(NO_REFRESH)
        see("Plan")

        restart()
        showSpaces()
        see("Plan")
        see(NO_REFRESH, seconds = 40)
        sync.set(Trouble.NONE)
        sync.putTab("tab-plan", "New plan", pages.a, "space-1")
        tap(NO_REFRESH)
        see("New plan")
        seeNoMore(NO_REFRESH)
    }

    /** The session was ended elsewhere: the app says so and asks for a new sign-in. The open pages stay. */
    @Test
    fun anEndedSessionIsExplainedAndKeepsTheOpenPages() {
        openSpaces()
        sync.set(Trouble.SESSION_ENDED)
        pull()
        see("the notice") { it.startsWith("Your Mozilla account sign-in ended") }
        assertFalse(shows("Plan"))
        tap("Back to browser")
        if (!showsWithin(5, "Settings")) openSwitcher(count = 2)
        see("the card Page A", matches = card("Page A"))
        see("the card Page B", matches = card("Page B"))
    }

    /** Signing out ends the session at Mozilla, takes the computer's tabs off the phone and changes nothing there. */
    @Test
    fun signingOutLeavesTheComputerAlone() {
        openSpaces()
        val before = sync.records("spaces").map(JSONObject::toString).toSet()
        tap("Back to browser")
        if (!showsWithin(3, "Settings")) openSwitcher(count = 2)
        tap("Settings")
        tap("Desktop Sync")
        for (attempt in 0 until 5) {
            if (shows("Sign out")) break
            swipe(0.5, 0.75, 0.5, 0.35)
        }
        tap("Sign out")
        see("Sign out?")
        tap("Sign out")
        waitUntil("The session ends at Mozilla", seconds = 60) { "POST /v1/session/destroy" in sync.received }
        assertEquals(before, sync.records("spaces").map(JSONObject::toString).toSet())

        restart()
        showSpaces()
        assertFalse(shows("Plan"))
    }

    private fun openSpaces() {
        launch()
        openSwitcher(count = 2)
        showSpaces()
        see("Plan", seconds = 40)
    }

    private fun showSpaces() {
        if (!showsWithin(5, "Show spaces")) openSwitcher(count = 2)
        tap("Show spaces")
        see("Back to browser")
    }

    private fun pull() {
        // The list takes no pull while the first load's spinner still leaves.
        SystemClock.sleep(1_000)
        swipe(0.4, 0.4, 0.4, 0.85, steps = 60)
    }

    private fun pinned(url: String) =
        sync.records("spaces").firstOrNull { it.optJSONObject("data")?.optString("url") == url }

    private fun bookmark(url: String) = sync.records("bookmarks").firstOrNull { it.optString("bmkUri") == url }

    private fun children(space: String): List<String> =
        sync.record("spaces", space)?.optJSONObject("data")?.optJSONArray("children")?.strings().orEmpty()

    private fun JSONArray.strings() = List(length(), ::getString)

    private companion object {
        const val NO_REFRESH = "Couldn't refresh. Tap to try again."
    }
}
