package de.kjell.zencompanion.engine

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import java.lang.ref.WeakReference
import java.util.UUID
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime

/**
 * Opens the system's windows a page needs an answer from: Google Play services
 * for passkeys before Android 14 and for security keys on every version. They
 * open over whichever of the app's screens is in front.
 */
internal class PageActivities(app: Application) :
    GeckoRuntime.ActivityDelegate,
    Application.ActivityLifecycleCallbacks {
    private var front = WeakReference<ComponentActivity>(null)

    /** What still waits for an answer, by the screen it was asked over. */
    private val waiting = HashMap<Activity, MutableList<() -> Unit>>()

    /**
     * What the engine asks the system with. The password manager's sheet opens
     * over the page like this, instead of alone on a black screen.
     */
    val context: Context = object : ContextWrapper(app) {
        override fun startIntentSender(
            intent: IntentSender,
            fillInIntent: Intent?,
            flagsMask: Int,
            flagsValues: Int,
            extraFlags: Int,
            options: Bundle?,
        ) {
            val from = front.get() ?: baseContext
            from.startIntentSender(intent, fillInIntent, flagsMask, flagsValues, extraFlags, options)
        }
    }

    init {
        app.registerActivityLifecycleCallbacks(this)
    }

    override fun onStartActivityForResult(intent: PendingIntent): GeckoResult<Intent> {
        val activity = front.get() ?: return GeckoResult.fromException(IllegalStateException("No screen in front"))
        val answer = GeckoResult<Intent>()
        var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
        val giveUp = {
            launcher?.unregister()
            answer.completeExceptionally(IllegalStateException("Screen gone"))
        }
        launcher = activity.activityResultRegistry.register(
            "page-${UUID.randomUUID()}",
            StartIntentSenderForResult(),
        ) { result ->
            launcher?.unregister()
            waiting[activity]?.remove(giveUp)
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                answer.complete(data)
            } else {
                answer.completeExceptionally(IllegalStateException("Dismissed"))
            }
        }
        runCatching { launcher.launch(IntentSenderRequest.Builder(intent.intentSender).build()) }.onFailure {
            launcher.unregister()
            answer.completeExceptionally(it)
            return answer
        }
        waiting.getOrPut(activity) { mutableListOf() } += giveUp
        return answer
    }

    override fun onActivityResumed(activity: Activity) {
        (activity as? ComponentActivity)?.let { front = WeakReference(it) }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (front.get() === activity) front.clear()
        // The answer would go to a screen that is no more, and the page wait for ever.
        waiting.remove(activity)?.forEach { it() }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
}
