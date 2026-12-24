package org.mozilla.geckoview

import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.GeckoBundle

// What GeckoView keeps to its package and the app's own engine part needs. The
// engine's version is pinned, so none of it can change unnoticed.

/**
 * The session's own line to its window in the engine. The app's engine module
 * (`assets/gecko/TaraEngine.sys.mjs`) listens on it.
 */
internal val GeckoSession.pageDispatcher: EventDispatcher
    get() = eventDispatcher

/**
 * [GeckoSession.setActive] without what it adds to a page going to rest: ten
 * seconds later that empties the graphics memory all pages share, and the one
 * on screen turns black until it next changes. Android's own word on short
 * memory reaches the engine all the same.
 */
internal fun GeckoSession.setRunning(running: Boolean) {
    if (running) return setActive(true)
    eventDispatcher.dispatch("GeckoView:SetActive", GeckoBundle().apply { putBoolean("active", false) })
    flushSessionState()
}

/** How much of the page the keyboard covers, so a focused field stays in sight. */
internal fun GeckoSession.keyboardCovers(height: Int) = onKeyboardHeight(height)

/** The name the engine knows a session's own jar by. */
internal fun engineContextId(contextId: String?): String? =
    contextId?.let(StorageController::createSafeSessionContextId)
