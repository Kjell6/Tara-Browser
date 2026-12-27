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

    /** A jar for a new private page, used by no other. */
    fun newProfile(): String = PREFIX + UUID.randomUUID()

    /**
     * The pages were read back as the app starts: their jars keep their
     * sign-ins.
     */
    fun startUp(profiles: Set<String>) {
        known += profiles
    }

    /**
     * Once per start, after [startUp]: what earlier runs left behind without a
     * page goes for good. Jars deleted while the app ran are among them: it may
     * have ended before the engine was through with one, so each is cleared
     * once more here.
     */
    fun sweep(context: Context) {
        val app = context.applicationContext
        Engine.whenReady(app) {
            val left = used(app) - known
            left.forEach(Engine.runtime(app).storageController::clearDataForSessionContext)
            // The engine writes its files a moment later; until then they stay noted.
            if (left.isNotEmpty()) main.postDelayed({ remember(app, used(app) - left) }, DELETE_DELAY_MS)
        }
    }

    /** A page is about to use [profile]. Written down first: the app can end without saying so. */
    fun adopt(context: Context, profile: String) {
        known += profile
        val used = used(context)
        if (profile !in used) remember(context, used + profile)
    }

    /** Every jar no open page uses any more goes, with all it held. */
    fun releaseAllExcept(context: Context, inUse: Set<String>) {
        val gone = known - inUse
        known -= gone
        val app = context.applicationContext
        gone.forEach { profile -> main.postDelayed({ delete(app, profile) }, DELETE_DELAY_MS) }
    }

    /** [jar] goes with the next start's [sweep] too, should the app end before the engine has cleared it. */
    fun sweepNextTime(context: Context, jar: String) = remember(context, used(context) + jar)

    private fun delete(context: Context, profile: String) {
        // Taken up again in the meantime, or never used at all. Its name stays
        // written down for the next start (see [sweep]).
        if (profile in known || profile !in used(context)) return
        Engine.whenReady(context) {
            Engine.runtime(context).storageController.clearDataForSessionContext(profile)
        }
    }

    private fun used(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_USED, null).orEmpty().toSet()

    private fun remember(context: Context, used: Set<String>) = prefs(context).edit(commit = true) { putStringSet(KEY_USED, used) }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
