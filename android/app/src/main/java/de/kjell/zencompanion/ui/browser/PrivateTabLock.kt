package de.kjell.zencompanion.ui.browser

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BrowserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Keeps private tabs behind the phone's biometrics when "Lock with
 * biometrics" is on (iOS `PrivateTabLock`).
 *
 * An unlock opens the private tabs for as long as one of them stays in front:
 * going from one to another, by a swipe, the way back or closing one, asks
 * nothing. Leaving them locks them all again at once: the tab switcher, a
 * normal tab, or the app leaving the screen even for a moment.
 *
 * A tab made private right here is open without the prompt, as the one who
 * made it is holding the phone, and so are the tabs opened from it. That
 * proves nothing about the owner, so every other private tab stays locked.
 *
 * Off by default. Android has no separate question for using biometrics: the
 * system prompt shown when the setting is turned on stands in for it, and the
 * screen lock (PIN, pattern, password) is always the way back.
 */
object PrivateTabLock {
    data class State(
        val enabled: Boolean = false,
        /** The owner unlocked, and a private tab has been in front ever since: all are open. */
        val open: Boolean = false,
        /**
         * The tabs open without the prompt, by lock ID (see
         * `PageSession.privateLockId`): made private here, or opened from one
         * that was open.
         */
        val unlocked: Set<String> = emptySet(),
        /** Counts the locks, so a page asks by itself once each time it comes to the front. */
        val lockCount: Int = 0,
        val authenticating: Boolean = false,
        /**
         * "Unlock manually": the prompt never comes up by itself, only from
         * the cover's Unlock button. Off, a locked tab in front asks right away.
         */
        val manual: Boolean = false,
        /**
         * The app is the one in front. Recents keeps it resumed, so the
         * lifecycle alone cannot tell; a prompt started there is thrown away.
         */
        val inFront: Boolean = true,
    ) {
        fun isLocked(page: String?): Boolean =
            enabled && page != null && !open && page !in unlocked

        /** Nothing is open any more, and the page in front may ask by itself again. */
        fun locked(): State = copy(open = false, unlocked = emptySet(), lockCount = lockCount + 1)

        /** The prompt knew the owner. */
        fun ownerUnlocked(): State = if (enabled) copy(open = true) else this

        /** [page] was made private here, or opened from [opener]. */
        fun openedPrivately(page: String, opener: String?): State =
            if (!enabled || (opener != null && isLocked(opener))) this else copy(unlocked = unlocked + page)

        /** Whether the private pages now on screen leave something open that has to lock. */
        fun locksWithFront(onScreen: Set<String>): Boolean =
            enabled && (open || unlocked.isNotEmpty()) && onScreen.all(::isLocked)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var loaded = false
    /** The prompt that is up when it is for opening a page, not for the setting. */
    private var pagePrompt: BiometricPrompt? = null

    /** Told by the activity as it comes to the front and leaves it. */
    fun setInFront(inFront: Boolean) {
        if (_state.value.inFront != inFront) _state.value = _state.value.copy(inFront = inFront)
    }

    /** Only asks less, never opens anything: no prompt needed to change it. */
    fun setUnlocksManually(context: Context, on: Boolean) {
        BrowserSettings.setUnlockPrivateTabsManually(context, on)
        _state.value = _state.value.copy(manual = on)
    }

    /** Faces and fingerprints the phone allows, then the screen lock. */
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        _state.value = _state.value.copy(
            enabled = BrowserSettings.getLockPrivateTabs(context),
            manual = BrowserSettings.getUnlockPrivateTabsManually(context),
        )
    }

    /** A tab was made private here, or opened from the open one. */
    fun didOpenPrivately(page: String, opener: String? = null) {
        _state.value = _state.value.openedPrivately(page, opener)
    }

    /**
     * Another page came to the front. With an open private page on screen,
     * itself or beside it in its split ([tab]), nothing locks. A normal tab,
     * a locked one or none at all locks everything.
     */
    fun frontPageChanged(page: String?, tab: Set<String> = emptySet()) {
        // Another page in front: a prompt for the one before goes.
        cancelUnlockPrompt()
        if (_state.value.locksWithFront(tab + setOfNotNull(page))) lock()
    }

    /** Told of every lock: the open pages stop the private ones' sound. */
    var onLock: (() -> Unit)? = null

    /**
     * The tab switcher, or the app leaving. A prompt that paused the app is
     * not leaving; `left` is the page or the app really gone from the screen,
     * which locks even while a prompt is up.
     */
    fun lock(left: Boolean = false) {
        val current = _state.value
        if (!current.enabled || (current.authenticating && !left)) return
        cancelUnlockPrompt()
        _state.value = current.locked()
        onLock?.invoke()
    }

    /** Whether the phone has a screen lock to check its owner with. */
    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Asks to open [page], and with it the private tabs while one of them is
     * in front.
     */
    suspend fun unlock(activity: FragmentActivity, page: String?): Boolean {
        val current = _state.value
        if (!current.isLocked(page)) return true
        val generation = current.lockCount
        val ok = authenticate(activity, activity.getString(R.string.private_lock_reason_unlock), opensPage = true)
        // The app left while the prompt was up: that lock stands.
        if (!ok || _state.value.lockCount != generation) return false
        _state.value = _state.value.ownerUnlocked()
        return true
    }

    /** Both ways need the owner: nobody holding the phone switches it away. */
    suspend fun setEnabled(activity: FragmentActivity, on: Boolean): Boolean {
        if (on == _state.value.enabled) return true
        // The screen lock was removed since: there is nothing left to check
        // the owner with, so turning it off cannot ask and need not.
        if (!on && !isAvailable(activity)) {
            BrowserSettings.setLockPrivateTabs(activity, false)
            _state.value = _state.value.locked().copy(enabled = false)
            return true
        }
        val reason = activity.getString(
            if (on) R.string.private_lock_reason_enable else R.string.private_lock_reason_disable,
        )
        if (!authenticate(activity, reason)) return false
        BrowserSettings.setLockPrivateTabs(activity, on)
        // A fresh lock: the page in front asks by itself again.
        _state.value = _state.value.locked().copy(enabled = on)
        // On: the private tabs open now lock as any lock does, sound and all.
        if (on) onLock?.invoke()
        return true
    }

    /** The page the prompt was for is no longer in front: the prompt goes at once. */
    fun cancelUnlockPrompt() {
        pagePrompt?.cancelAuthentication()
    }

    private suspend fun authenticate(activity: FragmentActivity, title: String, opensPage: Boolean = false): Boolean {
        if (_state.value.authenticating) return false
        _state.value = _state.value.copy(authenticating = true)
        try {
            return suspendCancellableCoroutine { continuation ->
                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (continuation.isActive) continuation.resume(true)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (continuation.isActive) continuation.resume(false)
                        }
                        // A face or finger not recognised: the prompt stays up
                        // for another try, so nothing ends here.
                    },
                )
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setAllowedAuthenticators(AUTHENTICATORS)
                    .build()
                if (opensPage) pagePrompt = prompt
                prompt.authenticate(info)
                continuation.invokeOnCancellation { prompt.cancelAuthentication() }
            }
        } finally {
            pagePrompt = null
            _state.value = _state.value.copy(authenticating = false)
        }
    }
}

/** The activity behind a composition, for the system's biometric prompt. */
internal tailrec fun Context.fragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.fragmentActivity()
    else -> null
}
