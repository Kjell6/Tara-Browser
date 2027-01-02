package de.kjell.zencompanion.ui.screens

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.ui.browser.BrowserCommand
import de.kjell.zencompanion.ui.browser.HeldKeys
import de.kjell.zencompanion.ui.browser.KeyPress
import de.kjell.zencompanion.ui.browser.ShortcutHints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A command and the key it came from. True when the key stops here. */
internal typealias ShortcutReceiver = (BrowserCommand, KeyPress) -> Boolean

/**
 * The window's shortcuts. The activity asks here before any view, the page
 * included, gets a key. Dialogs, sheets and menus are windows of their own:
 * while one is up no key comes by here, as no touch reaches what lies below.
 */
internal class ShortcutKeys {
    private val held = HeldKeys()
    private val receivers = ArrayList<() -> ShortcutReceiver>()

    /** The onboarding covers the browser inside the same window. */
    var isPaused = false

    fun dispatch(event: KeyEvent): Boolean = when (event.action) {
        KeyEvent.ACTION_DOWN -> held.down(event.press()) { command ->
            // The link sheet lies above the browser and came after it: only it is asked.
            !isPaused && receivers.lastOrNull()?.invoke()?.invoke(command, event.press()) == true
        }
        KeyEvent.ACTION_UP -> held.up(event.keyCode)
        else -> false
    }

    fun add(receiver: () -> ShortcutReceiver) {
        receivers += receiver
    }

    fun remove(receiver: () -> ShortcutReceiver) {
        receivers -= receiver
    }
}

/** Null where the app takes no shortcuts, in a web app's own window say. */
internal val LocalShortcutKeys = staticCompositionLocalOf<ShortcutKeys?> { null }

private fun KeyEvent.press(): KeyPress {
    fun written(meta: Int) = getUnicodeChar(meta).takeIf { it in 1..0xFFFF }?.toChar()
    return KeyPress(
        keyCode = keyCode,
        ctrl = isCtrlPressed,
        shift = isShiftPressed,
        alt = isAltPressed,
        meta = isMetaPressed,
        char = written(0),
        altChar = if (isAltPressed) written(metaState and ALT_KEYS) else null,
        repeated = repeatCount > 0,
    )
}

private const val ALT_KEYS = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON

@Composable
internal fun ReceiveShortcuts(receiver: ShortcutReceiver) {
    val keys = LocalShortcutKeys.current ?: return
    val current by rememberUpdatedState(receiver)
    DisposableEffect(keys) {
        val mine = { current }
        keys.add(mine)
        onDispose { keys.remove(mine) }
    }
}

/** What a shortcut can still do where its button is out of reach: nothing, but the page does not get it either. */
internal fun keepsFromPage(command: BrowserCommand, press: KeyPress): Boolean =
    !command.isCardKey && command != BrowserCommand.ESCAPE && !press.movesCursor

/** The two halves of one browser the shortcuts go to. Each keeps its own up to date. */
internal class ShortcutTargets {
    var page: ShortcutReceiver = ::keepsFromPage
    var cards: ShortcutReceiver = ::keepsFromPage
}

/**
 * The page's commands one after another. One that comes while a tab still
 * slides waits for it, so no slide is cut short or lost; past a few they are
 * dropped.
 */
internal class ShortcutQueue {
    private val waiting = ArrayDeque<BrowserCommand>()
    private var isRunning = false

    /** [run] says whether the ones behind it still make sense. */
    fun add(
        scope: CoroutineScope,
        command: BrowserCommand,
        repeated: Boolean,
        run: suspend (BrowserCommand) -> Boolean,
    ) {
        // A key held down keeps going, but stops as soon as it is let go.
        if (waiting.size >= if (repeated) 1 else MOST_WAITING) return
        waiting += command
        if (isRunning) return
        isRunning = true
        scope.launch {
            try {
                while (waiting.isNotEmpty()) if (!run(waiting.removeFirst())) break
            } finally {
                waiting.clear()
                isRunning = false
            }
        }
    }

    private companion object {
        const val MOST_WAITING = 3
    }
}

/** The card the arrow keys are on, and what the layout that shows the cards does with one. */
internal class CardKeys {
    var marked by mutableStateOf<String?>(null)
    /** The way a tap on the card goes. */
    var open: (OpenTab) -> Unit = {}
    /** The way the card's own Close goes. False while another card is still leaving. */
    var close: (OpenTab) -> Boolean = { false }
    /** Brings the card at this index into view. */
    var show: (Int) -> Unit = {}
}

/** A finger on the cards takes the keyboard's mark away. It sees the touch and leaves it alone. */
internal fun Modifier.touchClearsMark(keys: CardKeys): Modifier = pointerInput(keys) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        keys.marked = null
    }
}

/** Scrolls only as far as the card needs to be whole between the grid's paddings. */
internal suspend fun LazyGridState.scrollIntoView(index: Int) {
    val info = layoutInfo
    val cell = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (cell == null) {
        animateScrollToItem(index)
        return
    }
    val below = cell.offset.y + cell.size.height - (info.viewportEndOffset - info.afterContentPadding)
    when {
        cell.offset.y < 0 -> animateScrollBy(cell.offset.y.toFloat())
        below > 0 -> animateScrollBy(below.toFloat())
    }
}

/** What the system shows for Meta and /. */
internal fun shortcutGroup(context: Context): KeyboardShortcutGroup = KeyboardShortcutGroup(
    context.getString(R.string.shortcuts_title),
    ShortcutHints.mapNotNull { hint ->
        val label = hint.command.label ?: return@mapNotNull null
        KeyboardShortcutInfo(context.getString(label), hint.keyCode, hint.modifiers)
    },
)

@get:StringRes
private val BrowserCommand.label: Int?
    get() = when (this) {
        BrowserCommand.NEW_TAB -> R.string.shortcut_new_tab
        BrowserCommand.NEW_PRIVATE_TAB -> R.string.shortcut_new_private_tab
        BrowserCommand.CLOSE_TAB -> R.string.shortcut_close_tab
        BrowserCommand.REOPEN_TAB -> R.string.shortcut_reopen_tab
        BrowserCommand.NEXT_TAB -> R.string.shortcut_next_tab
        BrowserCommand.PREVIOUS_TAB -> R.string.shortcut_previous_tab
        BrowserCommand.TAB_SWITCHER -> R.string.shortcut_tab_switcher
        BrowserCommand.EDIT_ADDRESS -> R.string.shortcut_edit_address
        BrowserCommand.RELOAD -> R.string.browser_reload
        BrowserCommand.HARD_RELOAD -> R.string.browser_reload_hard
        BrowserCommand.BACK -> R.string.browser_back
        BrowserCommand.FORWARD -> R.string.browser_forward
        BrowserCommand.FIND -> R.string.browser_find_on_page
        BrowserCommand.PRINT -> R.string.page_menu_print
        BrowserCommand.HISTORY -> R.string.archive_history
        BrowserCommand.COPY_LINK -> R.string.browser_copy_link
        BrowserCommand.ESCAPE, BrowserCommand.LEFT, BrowserCommand.RIGHT, BrowserCommand.UP,
        BrowserCommand.DOWN, BrowserCommand.OPEN_CARD,
        -> null
    }
