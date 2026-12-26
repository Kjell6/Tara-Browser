package org.mozilla.geckoview

import android.text.InputType
import android.view.inputmethod.EditorInfo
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

/**
 * A plain text field that says nothing about it starts with a capital letter,
 * as in every Android browser but this engine's own. A field that asks for
 * small letters keeps them, and so do addresses and passwords.
 */
internal fun GeckoSession.startWithCapital(field: EditorInfo) {
    val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE or
        InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
    val capitals = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    if (field.inputType and plain != plain || field.inputType and capitals != 0) return
    if (askedCapitals(textInput) == "") {
        field.inputType = field.inputType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }
}

/** The field's `autocapitalize`; empty where the page gives none. */
private fun askedCapitals(input: SessionTextInput): String? = runCatching {
    val editable = SessionTextInput::class.java.getDeclaredField("mEditable")
        .apply { isAccessible = true }.get(input)
    GeckoEditable::class.java.getDeclaredField("mIMEAutocapitalize")
        .apply { isAccessible = true }.get(editable) as String
}.getOrNull()

/** How much shorter than the page its view is while the keyboard is up. Changes nothing without that. */
internal fun GeckoSession.keyboardCovers(height: Int) = onKeyboardHeight(height)

/** Scrolls to the field being typed in, once the view has its next size. */
internal fun GeckoSession.showFocusedField() =
    eventDispatcher.dispatch("GeckoView:ZoomToInput", GeckoBundle().apply { putBoolean("force", true) })

/** The name the engine knows a session's own jar by. */
internal fun engineContextId(contextId: String?): String? =
    contextId?.let(StorageController::createSafeSessionContextId)
