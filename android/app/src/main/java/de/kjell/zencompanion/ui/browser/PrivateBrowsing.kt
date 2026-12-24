package de.kjell.zencompanion.ui.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import de.kjell.zencompanion.engine.Engine
import java.util.UUID

/**
 * Website data for private pages: every private page keeps its data in a jar
 * of its own, so nothing it signs into reaches another page, private or not. A
 * popup a page opens shares its jar, or a sign-in in the popup would never
 * reach the page that asked for it. A jar stays with its page through a
 * restart and is deleted once the page has closed. Main thread only.
 */
object PrivateBrowsing {
    private const val PREFIX = "private-"
    private const val PREFS = "private_browsing"
    private const val KEY_USED = "used"

    /** A page needs a moment after it closes before it lets go. */
    private const val DELETE_DELAY_MS = 1_500L

    private val main = Handler(Looper.getMainLooper())

    /** Jars that may hold data: the stayed pages' from the start, and each one adopted since. */
    private val known = mutableSetOf<String>()

    /** What earlier runs left behind without a page is looked for once. */
    private var orphansChecked = false

    /** A jar for a new private page, used by no other. */
    fun newProfile(): String = PREFIX + UUID.randomUUID()

    /**
     * The pages were read back as the app starts: their jars keep their
     * sign-ins. Only noted: the engine is not woken for it before a page needs it.
     */
    fun startUp(profiles: Set<String>) {
        known += profiles
    }

    /** A page is about to use [profile]. Written down first: the app can end without saying so. */
    fun adopt(context: Context, profile: String) {
        known += profile
        val used = used(context)
        if (!orphansChecked) {
            orphansChecked = true
            (used - known).forEach { delete(context, it) }
        }
        if (profile !in used) remember(context, used(context) + profile)
    }

    /** Every jar no open page uses any more goes, with all it held. */
    fun releaseAllExcept(context: Context, inUse: Set<String>) {
        val gone = known - inUse
        known -= gone
        val app = context.applicationContext
        gone.forEach { profile -> main.postDelayed({ delete(app, profile) }, DELETE_DELAY_MS) }
    }

    private fun delete(context: Context, profile: String) {
        val used = used(context)
        // Taken up again in the meantime, or never used at all.
        if (profile in known || profile !in used) return
        Engine.whenReady(context) {
            Engine.runtime(context).storageController.clearDataForSessionContext(profile)
        }
        remember(context, used - profile)
    }

    private fun used(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_USED, null).orEmpty().toSet()

    private fun remember(context: Context, used: Set<String>) = prefs(context).edit { putStringSet(KEY_USED, used) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
