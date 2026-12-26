package de.kjell.zencompanion.ui.browser

import android.content.Context
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.firstVisits
import de.kjell.zencompanion.data.hostsFirstVisitedSince
import de.kjell.zencompanion.engine.Clearing
import de.kjell.zencompanion.engine.Engine

/**
 * The whole history, all closed tabs and everything websites left behind. Open
 * pages stay. Your Zen sign-in does not live in these stores.
 */
fun clearAllData(context: Context) {
    Engine.clear(context.applicationContext, Clearing(since = 0, until = System.currentTimeMillis()))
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
    val visits = BrowserHistory.visits.value
    val order = Clearing(
        since = since,
        until = System.currentTimeMillis(),
        newHosts = hostsFirstVisitedSince(visits, since),
        oldSites = firstVisits(visits.filter { it.lastVisited >= since && it.firstVisited < since }),
    )
    Engine.clear(app, order)
    BrowserHistory.removeSince(since)
    ClosedPages.removeSince(since)
}
