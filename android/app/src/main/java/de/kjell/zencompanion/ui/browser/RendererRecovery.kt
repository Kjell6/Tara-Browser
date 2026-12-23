package de.kjell.zencompanion.ui.browser

import android.os.SystemClock

/**
 * Whether a page whose renderer ended comes back by itself.
 *
 * The system ends renderers routinely while the app is away, whenever the app
 * in front needs their memory. That says nothing about the page, so it loads
 * again. Only a page that dies again soon after, with the reader in front of
 * it, is broken: it stays down and says so.
 */
class RendererRecovery(private val now: () -> Long = { SystemClock.elapsedRealtime() }) {
    private var lastRecoveredAt: Long? = null
    private var away = false

    /** True when the page should load again; counts as that attempt. */
    fun shouldRecover(): Boolean {
        // However often the system makes room while the app is away.
        if (away) return true
        val time = now()
        lastRecoveredAt?.let { if (time - it < WINDOW_MS) return false }
        lastRecoveredAt = time
        return true
    }

    /**
     * The app left the screen: what ends the renderer from here on is the
     * system making room, not the page.
     */
    fun appWentToBackground() {
        lastRecoveredAt = null
        away = true
    }

    fun appCameBack() {
        away = false
    }

    companion object {
        const val WINDOW_MS = 60_000L
    }
}
