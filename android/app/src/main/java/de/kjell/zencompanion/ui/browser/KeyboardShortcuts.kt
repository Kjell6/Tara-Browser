package de.kjell.zencompanion.ui.browser

import android.view.KeyEvent
import de.kjell.zencompanion.data.TabSortOrder

/** What a hardware keyboard can ask the browser for. */
internal enum class BrowserCommand(
    /** Held down, the key goes on. Anything else happens once per press. */
    val repeats: Boolean = false,
    /** The plain keys that mean something only to the tab switcher's cards. */
    val isCardKey: Boolean = false,
) {
    NEW_TAB,
    NEW_PRIVATE_TAB,
    CLOSE_TAB,
    REOPEN_TAB,
    NEXT_TAB(repeats = true),
    PREVIOUS_TAB(repeats = true),
    TAB_SWITCHER,
    EDIT_ADDRESS,
    RELOAD,
    HARD_RELOAD,
    BACK(repeats = true),
    FORWARD(repeats = true),
    FIND,
    PRINT,
    HISTORY,
    COPY_LINK,
    ESCAPE,
    LEFT(repeats = true, isCardKey = true),
    RIGHT(repeats = true, isCardKey = true),
    UP(repeats = true, isCardKey = true),
    DOWN(repeats = true, isCardKey = true),
    OPEN_CARD(isCardKey = true),
}

/** One key going down, without Android's own event, so the mapping is a plain function. */
internal data class KeyPress(
    val keyCode: Int,
    val ctrl: Boolean = false,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val meta: Boolean = false,
    /** What the key writes on this keyboard's layout on its own. */
    val char: Char? = null,
    /** What it writes with the Alt key that is down: a German `\` is AltGr and ß. */
    val altChar: Char? = null,
    val repeated: Boolean = false,
) {
    /** Alt and an arrow: in a text field that moves the cursor to the line's end. */
    val movesCursor: Boolean
        get() = alt && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT)
}

/** The command behind [press]; null for a key that is the page's, or the text field's. */
internal fun browserCommand(press: KeyPress): BrowserCommand? = with(press) {
    if (meta) return null
    // A sign the layout only has with AltGr: that Alt belongs to the sign.
    val sign = if (ctrl) pressedSign() else null
    when {
        sign == '\\' -> if (shift) BrowserCommand.TAB_SWITCHER else null
        sign == '[' -> if (shift) null else BrowserCommand.BACK
        sign == ']' -> if (shift) null else BrowserCommand.FORWARD
        ctrl && alt -> null
        ctrl -> ctrlCommand()
        alt -> when {
            shift -> null
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> BrowserCommand.BACK
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> BrowserCommand.FORWARD
            else -> null
        }
        shift -> null
        else -> when (keyCode) {
            KeyEvent.KEYCODE_F5 -> BrowserCommand.RELOAD
            KeyEvent.KEYCODE_ESCAPE -> BrowserCommand.ESCAPE
            KeyEvent.KEYCODE_DPAD_LEFT -> BrowserCommand.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> BrowserCommand.RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> BrowserCommand.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> BrowserCommand.DOWN
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> BrowserCommand.OPEN_CARD
            else -> null
        }
    }
}

private const val SIGNS = "\\[]"

/** The layout's own sign first, then the key that has it on a US keyboard. */
private fun KeyPress.pressedSign(): Char? {
    if (alt) return altChar?.takeIf { it in SIGNS }
    char?.takeIf { it in SIGNS }?.let { return it }
    return when (keyCode) {
        KeyEvent.KEYCODE_BACKSLASH -> '\\'
        KeyEvent.KEYCODE_LEFT_BRACKET -> '['
        KeyEvent.KEYCODE_RIGHT_BRACKET -> ']'
        else -> null
    }
}

/** The letter the layout writes; where it writes none (Cyrillic, say), the key's US one. */
private fun KeyPress.letter(): Char? =
    char?.lowercaseChar()?.takeIf { it in 'a'..'z' }
        ?: (keyCode - KeyEvent.KEYCODE_A).takeIf { it in 0..25 }?.let { 'a' + it }

private fun KeyPress.ctrlCommand(): BrowserCommand? = when {
    keyCode == KeyEvent.KEYCODE_TAB -> if (shift) BrowserCommand.PREVIOUS_TAB else BrowserCommand.NEXT_TAB
    keyCode == KeyEvent.KEYCODE_F5 -> if (shift) null else BrowserCommand.HARD_RELOAD
    shift -> when (letter()) {
        't' -> BrowserCommand.REOPEN_TAB
        'n', 'p' -> BrowserCommand.NEW_PRIVATE_TAB
        'r' -> BrowserCommand.HARD_RELOAD
        'c' -> BrowserCommand.COPY_LINK
        else -> null
    }
    else -> when (letter()) {
        't' -> BrowserCommand.NEW_TAB
        'w' -> BrowserCommand.CLOSE_TAB
        'l' -> BrowserCommand.EDIT_ADDRESS
        'r' -> BrowserCommand.RELOAD
        'f' -> BrowserCommand.FIND
        'p' -> BrowserCommand.PRINT
        'h' -> BrowserCommand.HISTORY
        else -> null
    }
}

/** A shortcut as the system's list of them (Meta and /) shows it. */
internal class ShortcutHint(val command: BrowserCommand, val keyCode: Int, val modifiers: Int)

internal val ShortcutHints: List<ShortcutHint> = run {
    val ctrl = KeyEvent.META_CTRL_ON
    val ctrlShift = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
    listOf(
        ShortcutHint(BrowserCommand.NEW_TAB, KeyEvent.KEYCODE_T, ctrl),
        ShortcutHint(BrowserCommand.NEW_PRIVATE_TAB, KeyEvent.KEYCODE_N, ctrlShift),
        ShortcutHint(BrowserCommand.CLOSE_TAB, KeyEvent.KEYCODE_W, ctrl),
        ShortcutHint(BrowserCommand.REOPEN_TAB, KeyEvent.KEYCODE_T, ctrlShift),
        ShortcutHint(BrowserCommand.NEXT_TAB, KeyEvent.KEYCODE_TAB, ctrl),
        ShortcutHint(BrowserCommand.PREVIOUS_TAB, KeyEvent.KEYCODE_TAB, ctrlShift),
        ShortcutHint(BrowserCommand.TAB_SWITCHER, KeyEvent.KEYCODE_BACKSLASH, ctrlShift),
        ShortcutHint(BrowserCommand.EDIT_ADDRESS, KeyEvent.KEYCODE_L, ctrl),
        ShortcutHint(BrowserCommand.BACK, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.META_ALT_ON),
        ShortcutHint(BrowserCommand.FORWARD, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.META_ALT_ON),
        ShortcutHint(BrowserCommand.RELOAD, KeyEvent.KEYCODE_R, ctrl),
        ShortcutHint(BrowserCommand.HARD_RELOAD, KeyEvent.KEYCODE_R, ctrlShift),
        ShortcutHint(BrowserCommand.FIND, KeyEvent.KEYCODE_F, ctrl),
        ShortcutHint(BrowserCommand.COPY_LINK, KeyEvent.KEYCODE_C, ctrlShift),
        ShortcutHint(BrowserCommand.PRINT, KeyEvent.KEYCODE_P, ctrl),
        ShortcutHint(BrowserCommand.HISTORY, KeyEvent.KEYCODE_H, ctrl),
    )
}

/**
 * Keeps a key with whoever took its press: the release and the repeats of a
 * shortcut never reach the page, and those of any other key always do.
 */
internal class HeldKeys {
    private val held = HashSet<Int>()

    /** Whether the key stops here. [run] says whether the command was for the browser. */
    fun down(press: KeyPress, run: (BrowserCommand) -> Boolean): Boolean {
        val command = browserCommand(press)
        if (press.repeated) {
            if (press.keyCode !in held) return false
            if (command?.repeats == true) run(command)
            return true
        }
        held.remove(press.keyCode)
        if (command == null || !run(command)) return false
        held.add(press.keyCode)
        return true
    }

    fun up(keyCode: Int): Boolean = held.remove(keyCode)
}

/**
 * Whether a step through the tabs goes to the right. Sorted by last use the
 * newest tab is the rightmost, and Ctrl+Tab goes back to the one before it.
 */
internal fun stepsRight(command: BrowserCommand, sortOrder: TabSortOrder): Boolean =
    (command == BrowserCommand.NEXT_TAB) == (sortOrder == TabSortOrder.CREATED)

/**
 * The card an arrow key marks, null where it changes nothing. [start] is the
 * card the first press marks. A [columns] of null is the deck: one row.
 */
internal fun movedMark(command: BrowserCommand, marked: Int?, start: Int, count: Int, columns: Int?): Int? {
    if (count <= 0) return null
    val upOrDown = command == BrowserCommand.UP || command == BrowserCommand.DOWN
    if (columns == null && upOrDown) return null
    if (marked == null) return start.coerceIn(0, count - 1)
    val row = columns ?: 1
    val next = when (command) {
        BrowserCommand.LEFT -> marked - 1
        BrowserCommand.RIGHT -> marked + 1
        BrowserCommand.UP -> marked - row
        // A last row that is not full: down from above its gap is its last card.
        BrowserCommand.DOWN -> if (marked / row < (count - 1) / row) minOf(marked + row, count - 1) else marked
        else -> marked
    }
    return next.takeIf { it in 0 until count && it != marked }
}
