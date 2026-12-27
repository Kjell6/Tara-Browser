package de.kjell.zencompanion.engine

/**
 * Tells the reader's own scrolling from every other move of the page. The
 * engine counts a pinch, a double tap and its zoom to a field as the reader's
 * too, and may still report the old document while the next one is on its way.
 */
internal class ReaderScroll {
    /** Where the document is scrolled to, in CSS pixels. */
    var y = 0
        private set
    private var zoom = 0f

    /** A finger has been on the page since its document began to load. */
    private var touched = false

    fun onTouch() {
        touched = true
    }

    fun onLoadStarted() {
        touched = false
    }

    fun onNewDocument() {
        y = 0
    }

    /** Whether the move to [y] was the reader scrolling. */
    fun onMove(y: Int, zoom: Float, byUser: Boolean): Boolean {
        val zoomed = zoom != this.zoom
        this.y = y
        this.zoom = zoom
        return byUser && touched && !zoomed
    }
}
