package de.kjell.zencompanion.ui.browser

import android.content.Context
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.hostsFirstVisitedSince
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.engine.PageView
import org.mozilla.geckoview.StorageController

/**
 * The whole history, all closed tabs and everything websites left behind. Open
 * pages stay. Your Zen sign-in does not live in these stores.
 */
fun clearAllData(context: Context) {
    val app = context.applicationContext
    Engine.whenReady(app) {
        PageView.visitedLinks.clear()
        Engine.runtime(app).storageController.clearData(StorageController.ClearFlags.ALL)
        Engine.forgetCertificates()
    }
    SitePermissions.clear()
    BrowserHistory.clear()
    ClosedPages.removeAll()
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
