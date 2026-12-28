package de.kjell.zencompanion.ui.browser

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import de.kjell.zencompanion.data.ClosedPageReason
import de.kjell.zencompanion.ui.BrowserRepository

/** What the browser does differently inside the link sheet. */
internal class LinkSheetControls(
    /** The sheet's page becomes a tab of the browser. */
    val onKeep: () -> Unit,
    val onClose: () -> Unit,
    val pull: LinkSheetPull,
    /** Where the bar's ground begins in the window, and the page ends. */
    val onBarTop: (Float) -> Unit,
)

/** A pull on the page at its very top: it moves the sheet, not the page. */
internal interface LinkSheetPull {
    fun by(dy: Float)

    /** The finger let go at [velocity], pixels a second, down being positive. */
    fun end(velocity: Float)
}

/** Set for the browser inside the link sheet, null for the browser with the tabs. */
internal val LocalLinkSheet = staticCompositionLocalOf<LinkSheetControls?> { null }

/**
 * A link another app handed over, in a sheet above whatever the app shows.
 *
 * The sheet is the browser itself on a page store of its own, so its page is
 * never a tab: it closes into the archive, or moves with its live view into
 * the browser ("Keep tab"). This is the state; `LinkSheetHost` draws it.
 */
class LinkSheet internal constructor(
    val pages: BrowserPages,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    /** A picture of the whole window, over the change from sheet to tab, and where the sheet and its parts are in it. */
    internal class Kept(val picture: Bitmap?, val bounds: Rect, val pageTop: Float, val barTop: Float) {
        /** The page is in its tab: the picture may open up. */
        var opens by mutableStateOf(false)
    }

    /** The sheet is there, on its way in or out included. */
    var isShown by mutableStateOf(false)
        private set

    /** Where it is heading: false while it slides down. */
    internal var isWanted by mutableStateOf(false)
        private set

    /** Counts the links, so one that arrives as the sheet goes down brings it up again. */
    internal var openings by mutableIntStateOf(0)
        private set

    internal var kept by mutableStateOf<Kept?>(null)

    private var leftAt: Long? = null

    init {
        // The app was ended with the sheet up: its page is in the archive now.
        pages.closeEverything(ClosedPageReason.AUTOMATIC)
    }

    /** Opens [url] in the sheet. A link already there goes to the archive. */
    fun open(url: String) {
        pages.openAlone(url)
        isShown = true
        isWanted = true
        openings++
    }

    /** Takes the sheet down. Its page goes to the archive once it is gone. */
    fun close() {
        isWanted = false
    }

    /** The sheet is off the screen, by the finger or by its button. */
    internal fun finish(reason: ClosedPageReason = ClosedPageReason.MANUAL) {
        if (!isShown) return
        isShown = false
        isWanted = false
        leftAt = null
        pages.closeEverything(reason)
    }

    /** The page moves into [browser] just as it is. [picture] covers the change. */
    internal fun keep(browser: BrowserPages, picture: Kept?) {
        if (!isShown || pages.active == null) return
        pages.handOver(browser)
        isShown = false
        isWanted = false
        leftAt = null
        kept = picture
    }

    fun appLeft() {
        leftAt = if (isShown) now() else null
        if (!isShown) return
        pages.appWentToBackground()
        pages.saveStayingPages()
    }

    fun appReturned() {
        val left = leftAt
        leftAt = null
        pages.appCameBack()
        if (left != null && now() - left >= LIFETIME_MS) finish(ClosedPageReason.AUTOMATIC)
    }

    companion object {
        /** How long the sheet waits for the reader while another app is in front. */
        const val LIFETIME_MS = 60L * 60 * 1000

        /** The app's one sheet, once the browser is up. */
        @Volatile
        var current: LinkSheet? = null
            private set

        fun shared(context: Context, repository: BrowserRepository): LinkSheet =
            current ?: synchronized(this) {
                current ?: LinkSheet(BrowserPages.linkSheet(context, repository)).also { current = it }
            }
    }
}
