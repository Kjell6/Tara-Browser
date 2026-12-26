package de.kjell.zencompanion

import android.app.Application
import de.kjell.zencompanion.ui.browser.ImageSearchPictures
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.data.AppContextHolder
import de.kjell.zencompanion.data.BrowserDownloadHistory
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.ContentBlocking
import de.kjell.zencompanion.data.FirstLaunch
import de.kjell.zencompanion.data.OpenPagesStore
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.SiteTranslationRulesStore
import de.kjell.zencompanion.data.SnapshotCache
import de.kjell.zencompanion.favicon.FaviconLoader
import de.kjell.zencompanion.supporter.SupporterStore
import de.kjell.zencompanion.sync.DesktopSync
import de.kjell.zencompanion.ui.browser.BrowserDownloadCentre
import kotlin.concurrent.thread

class ZenCompanionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Before anything writes preferences: tells an update from a fresh
        // install, so the onboarding opens on the right page.
        FirstLaunch(this).record(BuildConfig.VERSION_NAME)
        AppContextHolder.initialize(this)
        readAhead()
        FaviconLoader.initialize(this)
        ContentBlocking.start(this)
        SitePermissions.start(this)
        SiteTranslationRulesStore.start(this)
        BrowserHistory.start(this)
        ClosedPages.start(this)
        BrowserDownloadHistory.start(this)
        BrowserDownloadCentre.init(this)
        ImageSearchPictures.clearLeftovers(this)
        SupporterStore.shared(this).start()
        DesktopSync.clearLeftovers(this)
    }

    /**
     * What the first frame needs from disk, read while the system still sets up
     * the activity. The first screen reads the same things itself: whatever is
     * not here yet it waits for, whatever is it no longer has to read. The
     * account is the slow one, it goes through the keystore.
     */
    private fun readAhead() {
        thread(name = "read-ahead") {
            runCatching {
                OpenPagesStore.shared(this)
                if (AccountStore.load(this) != null) SnapshotCache.cachedSnapshotShared
            }
        }
    }
}
