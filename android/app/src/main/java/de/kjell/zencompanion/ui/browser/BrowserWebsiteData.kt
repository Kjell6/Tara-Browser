package de.kjell.zencompanion.ui.browser

import android.content.Context
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.hostsFirstVisitedSince
import de.kjell.zencompanion.engine.Engine
import org.mozilla.geckoview.StorageController

/**
 * Everything websites left behind. Open pages and history are the reader's own
 * and stay. Your Zen sign-in does not live in these stores.
 */
fun clearBrowserWebsiteData(context: Context) {
    val app = context.applicationContext
    Engine.whenReady(app) {
        Engine.runtime(app).storageController.clearData(StorageController.ClearFlags.ALL)
        Engine.forgetCertificates()
    }
    SitePermissions.clear()
}

/**
 * What came in since [since]: history, closed tabs, cookies, and the storage of
 * sites that were new then. A cookie from before stays, and with it the
 * sign-in. The cache carries no sign-in and goes whole.
 */
fun clearRecentData(context: Context, since: Long) {
    val app = context.applicationContext
    val newHosts = hostsFirstVisitedSince(BrowserHistory.visits.value, since)
    BrowserHistory.removeSince(since)
    ClosedPages.removeSince(since)
    Engine.clearSince(app, since, newHosts)
}
