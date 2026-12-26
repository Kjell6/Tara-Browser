package de.kjell.zencompanion

import de.kjell.zencompanion.ui.browser.PrivateTabLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What keeps the private tabs open and what locks them (iOS
 * `PrivateTabLockTests`). The prompt is the system's: `ownerUnlocked` stands
 * in for its answer.
 */
class PrivateTabLockTests {
    private val locked = PrivateTabLock.State(enabled = true)

    /** The state after the pages in [onScreen] came to the front. */
    private fun PrivateTabLock.State.front(vararg onScreen: String): PrivateTabLock.State =
        if (locksWithFront(onScreen.toSet())) locked() else this

    @Test
    fun goingBetweenPrivateTabsKeepsThemOpen() {
        val open = locked.ownerUnlocked()
        val there = open.front("two")
        assertFalse(there.isLocked("two"))
        val back = there.front("one")
        assertFalse(back.isLocked("one"))
        assertEquals("Nothing asks again", open.lockCount, back.lockCount)
    }

    @Test
    fun theWayBackFromALinksNewTabIsOpen() {
        val back = locked.ownerUnlocked().openedPrivately("link", "one").front("link").front("one")
        assertFalse(back.isLocked("one"))
    }

    @Test
    fun theWayBackToATabMadePrivateHereIsOpen() {
        val back = locked.openedPrivately("one", null).openedPrivately("two", "one").front("two").front("one")
        assertFalse(back.isLocked("one"))
    }

    @Test
    fun theNormalHalfOfASplitKeepsThePrivateOneOpen() {
        // Only the private half is on the list, whichever half has the bar.
        assertFalse(locked.ownerUnlocked().front("one").isLocked("one"))
    }

    @Test
    fun aNormalTabInFrontLocksEverything() {
        val left = locked.ownerUnlocked().openedPrivately("two", "one").front()
        assertTrue(left.isLocked("one"))
        assertTrue(left.isLocked("two"))
        assertTrue("Coming back asks again", left.front("one").isLocked("one"))
    }

    @Test
    fun theTabSwitcherOrLeavingTheAppLocksEverything() {
        val left = locked.ownerUnlocked().front("two").locked()
        assertTrue(left.isLocked("one"))
        assertTrue(left.isLocked("two"))
        assertEquals(1, left.lockCount)
    }

    @Test
    fun aTabMadePrivateHereOpensNoOther() {
        val made = locked.openedPrivately("one", null)
        assertFalse(made.isLocked("one"))
        assertTrue("Nobody proved to be the owner", made.isLocked("two"))
        val other = made.front("two")
        assertTrue(other.isLocked("two"))
        assertTrue(other.isLocked("one"))
    }

    @Test
    fun aTabOpenedFromALockedOneStaysLocked() {
        assertTrue(locked.openedPrivately("two", "one").isLocked("two"))
    }

    @Test
    fun nothingIsLockedWhileTheSettingIsOff() {
        assertFalse(PrivateTabLock.State().ownerUnlocked().locked().isLocked("one"))
    }
}
