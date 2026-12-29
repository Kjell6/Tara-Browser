package de.kjell.zencompanion.webapp

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.LabeledIntent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.service.chooser.ChooserAction
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutManagerCompat
import de.kjell.zencompanion.R
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.ui.screens.pageHost
import org.json.JSONTokener

/** A busy page answers late or never; the share sheet does not wait for it. */
private const val PAGE_FACTS_TIMEOUT_MS = 400L

/** One of Tara's own actions in the share sheet, apart from the apps. */
internal class ShareAction(@DrawableRes val icon: Int, @StringRes val label: Int, val intent: Intent)

/**
 * The share sheet for the page in [pageView], with "Send to Device" in it where
 * the page can go to another device, and "Add to Home Screen" where the
 * launcher takes shortcuts.
 */
internal fun sharePage(
    context: Context,
    pageView: PageView?,
    url: String,
    title: String,
    offersSendToDevice: Boolean,
) {
    if (url.isEmpty()) return
    val send = if (offersSendToDevice) {
        listOf(
            ShareAction(
                R.drawable.ic_send_to_device,
                R.string.send_tab_title,
                SendToDeviceActivity.intent(context, url, title),
            ),
        )
    } else {
        emptyList()
    }
    if (pageView == null || pageHost(url) == null || !ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
        shareUrl(context, url, title, send)
        return
    }
    var shared = false
    fun share(facts: String?) {
        if (shared) return
        shared = true
        val add = ShareAction(
            R.drawable.ic_add_to_home_screen,
            R.string.home_screen_add,
            AddToHomeScreenActivity.intent(context, url, title, facts),
        )
        shareUrl(context, url, title, send + add)
    }
    pageView.evaluateJavascript(PAGE_FACTS_SCRIPT) { raw ->
        share(runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull())
    }
    Handler(Looper.getMainLooper()).postDelayed({ share(null) }, PAGE_FACTS_TIMEOUT_MS)
}

/** The share sheet for an address, with [actions] beside the apps. */
internal fun shareUrl(context: Context, url: String, title: String, actions: List<ShareAction> = emptyList()) {
    if (url.isEmpty()) return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        if (title.isNotEmpty()) putExtra(Intent.EXTRA_SUBJECT, title)
    }
    val chooser = Intent.createChooser(intent, null)
    if (actions.isNotEmpty()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            chooser.putExtra(
                Intent.EXTRA_CHOOSER_CUSTOM_ACTIONS,
                actions.map { action ->
                    ChooserAction.Builder(
                        Icon.createWithResource(context, action.icon),
                        context.getString(action.label),
                        PendingIntent.getActivity(
                            context,
                            0,
                            action.intent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    ).build()
                }.toTypedArray(),
            )
        } else {
            // No actions in the sheet before Android 14: they stand among the
            // apps, where the system takes two at most.
            chooser.putExtra(
                Intent.EXTRA_INITIAL_INTENTS,
                actions.map { LabeledIntent(it.intent, context.packageName, it.label, it.icon) }
                    .toTypedArray<Parcelable>(),
            )
        }
    }
    runCatching { context.startActivity(chooser) }
}
