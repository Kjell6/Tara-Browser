package de.kjell.zencompanion

import android.view.KeyEvent
import de.kjell.zencompanion.data.TabSortOrder
import de.kjell.zencompanion.data.turnedForStep
import de.kjell.zencompanion.ui.browser.BrowserCommand
import de.kjell.zencompanion.ui.browser.HeldKeys
import de.kjell.zencompanion.ui.browser.KeyPress
import de.kjell.zencompanion.ui.browser.ShortcutHints
import de.kjell.zencompanion.ui.browser.browserCommand
import de.kjell.zencompanion.ui.browser.movedMark
import de.kjell.zencompanion.ui.browser.stepsRight
import de.kjell.zencompanion.ui.screens.ShortcutQueue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardShortcutsTests {
    private fun ctrl(keyCode: Int, char: Char? = null, shift: Boolean = false) =
        browserCommand(KeyPress(keyCode, ctrl = true, shift = shift, char = char))

    @Test
    fun theControlKeysNameTheirCommands() {
        assertEquals(BrowserCommand.NEW_TAB, ctrl(KeyEvent.KEYCODE_T, 't'))
        assertEquals(BrowserCommand.REOPEN_TAB, ctrl(KeyEvent.KEYCODE_T, 't', shift = true))
        assertEquals(BrowserCommand.CLOSE_TAB, ctrl(KeyEvent.KEYCODE_W, 'w'))
        assertEquals(BrowserCommand.NEXT_TAB, ctrl(KeyEvent.KEYCODE_TAB))
        assertEquals(BrowserCommand.PREVIOUS_TAB, ctrl(KeyEvent.KEYCODE_TAB, shift = true))
        assertEquals(BrowserCommand.NEW_PRIVATE_TAB, ctrl(KeyEvent.KEYCODE_N, 'n', shift = true))
        assertEquals(BrowserCommand.NEW_PRIVATE_TAB, ctrl(KeyEvent.KEYCODE_P, 'p', shift = true))
        assertEquals(BrowserCommand.PRINT, ctrl(KeyEvent.KEYCODE_P, 'p'))
        assertEquals(BrowserCommand.EDIT_ADDRESS, ctrl(KeyEvent.KEYCODE_L, 'l'))
        assertEquals(BrowserCommand.FIND, ctrl(KeyEvent.KEYCODE_F, 'f'))
        assertEquals(BrowserCommand.HISTORY, ctrl(KeyEvent.KEYCODE_H, 'h'))
        assertEquals(BrowserCommand.COPY_LINK, ctrl(KeyEvent.KEYCODE_C, 'c', shift = true))
        assertEquals(BrowserCommand.RELOAD, ctrl(KeyEvent.KEYCODE_R, 'r'))
        assertEquals(BrowserCommand.HARD_RELOAD, ctrl(KeyEvent.KEYCODE_R, 'r', shift = true))
        assertEquals(BrowserCommand.HARD_RELOAD, ctrl(KeyEvent.KEYCODE_F5))
        assertEquals(BrowserCommand.RELOAD, browserCommand(KeyPress(KeyEvent.KEYCODE_F5)))
    }

    @Test
    fun editingKeysAndThePagesOwnKeysAreLeftAlone() {
        for (letter in "cvxazy") {
            assertNull(ctrl(KeyEvent.KEYCODE_A + (letter - 'a'), letter))
        }
        assertNull(ctrl(KeyEvent.KEYCODE_Z, 'z', shift = true))
        assertNull(browserCommand(KeyPress(KeyEvent.KEYCODE_T, char = 't')))
        assertNull(browserCommand(KeyPress(KeyEvent.KEYCODE_T, ctrl = true, alt = true, char = 't')))
        assertNull(browserCommand(KeyPress(KeyEvent.KEYCODE_T, ctrl = true, meta = true, char = 't')))
        assertNull(browserCommand(KeyPress(KeyEvent.KEYCODE_DPAD_LEFT, shift = true)))
        assertNull(browserCommand(KeyPress(KeyEvent.KEYCODE_ESCAPE, shift = true)))
    }

    @Test
    fun lettersGoByTheLayout() {
        // The key that is Z on a US keyboard writes a W on a French one.
        assertEquals(BrowserCommand.CLOSE_TAB, ctrl(KeyEvent.KEYCODE_Z, 'w'))
        assertNull(ctrl(KeyEvent.KEYCODE_W, 'z'))
        // A layout without Latin letters: where the letter is on a US keyboard.
        assertEquals(BrowserCommand.NEW_TAB, ctrl(KeyEvent.KEYCODE_T, 'е'))
    }

    @Test
    fun signsAreFoundOnTheirKeyAndBehindAltGr() {
        assertEquals(BrowserCommand.TAB_SWITCHER, ctrl(KeyEvent.KEYCODE_BACKSLASH, '\\', shift = true))
        assertEquals(BrowserCommand.BACK, ctrl(KeyEvent.KEYCODE_LEFT_BRACKET, '['))
        assertEquals(BrowserCommand.FORWARD, ctrl(KeyEvent.KEYCODE_RIGHT_BRACKET, ']'))
        fun altGr(keyCode: Int, char: Char, altChar: Char, shift: Boolean = false) =
            browserCommand(KeyPress(keyCode, ctrl = true, shift = shift, alt = true, char = char, altChar = altChar))
        assertEquals(BrowserCommand.TAB_SWITCHER, altGr(KeyEvent.KEYCODE_SLASH, 'ß', '\\', shift = true))
        assertEquals(BrowserCommand.BACK, altGr(KeyEvent.KEYCODE_8, '8', '['))
        assertEquals(BrowserCommand.FORWARD, altGr(KeyEvent.KEYCODE_9, '9', ']'))
        assertNull(altGr(KeyEvent.KEYCODE_Q, 'q', '@'))
    }

    @Test
    fun altArrowsGoBackAndMoveTheCursorInAField() {
        val left = KeyPress(KeyEvent.KEYCODE_DPAD_LEFT, alt = true)
        assertEquals(BrowserCommand.BACK, browserCommand(left))
        assertTrue(left.movesCursor)
        assertEquals(BrowserCommand.FORWARD, browserCommand(KeyPress(KeyEvent.KEYCODE_DPAD_RIGHT, alt = true)))
        assertFalse(KeyPress(KeyEvent.KEYCODE_LEFT_BRACKET, ctrl = true, char = '[').movesCursor)
    }

    @Test
    fun everyListedShortcutDoesWhatItsLineSays() {
        for (hint in ShortcutHints) {
            val press = KeyPress(
                hint.keyCode,
                ctrl = hint.modifiers and KeyEvent.META_CTRL_ON != 0,
                shift = hint.modifiers and KeyEvent.META_SHIFT_ON != 0,
                alt = hint.modifiers and KeyEvent.META_ALT_ON != 0,
            )
            assertEquals(hint.command, browserCommand(press))
        }
    }

    @Test
    fun aTakenKeyIsTakenToItsReleaseAndOnlySomeRepeat() {
        val keys = HeldKeys()
        val ran = mutableListOf<BrowserCommand>()
        val run = { command: BrowserCommand -> ran += command; true }
        val newTab = KeyPress(KeyEvent.KEYCODE_T, ctrl = true, char = 't')
        assertTrue(keys.down(newTab, run))
        assertTrue(keys.down(newTab.copy(repeated = true), run))
        assertEquals(listOf(BrowserCommand.NEW_TAB), ran)
        assertTrue(keys.up(newTab.keyCode))
        assertFalse(keys.up(newTab.keyCode))

        val next = KeyPress(KeyEvent.KEYCODE_TAB, ctrl = true)
        keys.down(next, run)
        keys.down(next.copy(repeated = true), run)
        assertEquals(2, ran.count { it == BrowserCommand.NEXT_TAB })
    }

    @Test
    fun aKeyThePageGotStaysThePages() {
        val keys = HeldKeys()
        val escape = KeyPress(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(keys.down(escape) { false })
        // Something opened meanwhile: the held key does not start to close it.
        assertFalse(keys.down(escape.copy(repeated = true)) { true })
        assertFalse(keys.up(escape.keyCode))
    }

    @Test
    fun ctrlTabGoesToTheTabBeforeOrToTheNextOneInTheRow() {
        assertFalse(stepsRight(BrowserCommand.NEXT_TAB, TabSortOrder.LAST_USED))
        assertTrue(stepsRight(BrowserCommand.PREVIOUS_TAB, TabSortOrder.LAST_USED))
        assertTrue(stepsRight(BrowserCommand.NEXT_TAB, TabSortOrder.CREATED))
        assertFalse(stepsRight(BrowserCommand.PREVIOUS_TAB, TabSortOrder.CREATED))
    }

    @Test
    fun atAnEndTheRowTurnsByOne() {
        val row = listOf("a", "b", "c")
        assertEquals(row, turnedForStep(row, "b", toRight = true))
        assertEquals(listOf("b", "c", "a"), turnedForStep(row, "c", toRight = true))
        assertEquals(listOf("c", "a", "b"), turnedForStep(row, "a", toRight = false))
        assertEquals(listOf("b", "a"), turnedForStep(listOf("a", "b"), "b", toRight = true))
        assertNull(turnedForStep(listOf("a"), "a", toRight = true))
    }

    @Test
    fun arrowsInTheDeckMoveAlongItsOneRow() {
        fun moved(command: BrowserCommand, marked: Int?) = movedMark(command, marked, start = 2, count = 3, columns = null)
        assertEquals(2, moved(BrowserCommand.LEFT, null))
        assertEquals(1, moved(BrowserCommand.LEFT, 2))
        assertNull(moved(BrowserCommand.RIGHT, 2))
        assertNull(moved(BrowserCommand.LEFT, 0))
        assertNull(moved(BrowserCommand.UP, null))
        assertNull(moved(BrowserCommand.DOWN, 1))
    }

    @Test
    fun arrowsInTheGridMoveByCardAndByRow() {
        // 0 1 / 2 3 / 4
        fun moved(command: BrowserCommand, marked: Int?) = movedMark(command, marked, start = 4, count = 5, columns = 2)
        assertEquals(4, moved(BrowserCommand.UP, null))
        assertEquals(2, moved(BrowserCommand.UP, 4))
        assertEquals(2, moved(BrowserCommand.RIGHT, 1))
        assertEquals(4, moved(BrowserCommand.DOWN, 3))
        assertNull(moved(BrowserCommand.DOWN, 4))
        assertNull(moved(BrowserCommand.UP, 1))
        assertNull(movedMark(BrowserCommand.DOWN, 2, start = 0, count = 4, columns = 2))
        assertNull(movedMark(BrowserCommand.LEFT, null, start = 0, count = 0, columns = 2))
    }

    @Test
    fun commandsWaitForTheSlideBeforeThemAndNoMoreThanThree() {
        val scope = TestScope(StandardTestDispatcher())
        val queue = ShortcutQueue()
        val slide = CompletableDeferred<Unit>()
        val ran = mutableListOf<BrowserCommand>()
        fun press(command: BrowserCommand, repeated: Boolean = false) = queue.add(scope, command, repeated) {
            ran += it
            slide.await()
            true
        }
        press(BrowserCommand.NEXT_TAB)
        scope.testScheduler.runCurrent()
        press(BrowserCommand.NEW_TAB)
        // Held down, a key does not pile up behind what waits.
        press(BrowserCommand.NEXT_TAB, repeated = true)
        press(BrowserCommand.CLOSE_TAB)
        press(BrowserCommand.PREVIOUS_TAB)
        press(BrowserCommand.RELOAD)
        assertEquals(listOf(BrowserCommand.NEXT_TAB), ran)
        slide.complete(Unit)
        scope.testScheduler.runCurrent()
        assertEquals(
            listOf(BrowserCommand.NEXT_TAB, BrowserCommand.NEW_TAB, BrowserCommand.CLOSE_TAB, BrowserCommand.PREVIOUS_TAB),
            ran,
        )
    }
}
