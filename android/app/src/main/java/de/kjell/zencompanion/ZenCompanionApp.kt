package de.kjell.zencompanion

import android.app.Application
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.favicon.FaviconLoader
import de.kjell.zencompanion.supporter.SupporterStore
import de.kjell.zencompanion.sync.DesktopSync
import de.kjell.zencompanion.ui.browser.BrowserDownloadCentre
import de.kjell.zencompanion.ui.browser.ImageSearchPictures
import java.io.File
import kotlin.concurrent.thread

class ZenCompanionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The engine draws and runs pages in processes of its own, which start
        // the app's class too: none of what follows is theirs.
        if (!isMainProcess()) return
        // Before anything writes preferences: tells an update from a fresh
        // install, so the onboarding opens on the right page.
        FirstLaunch(this).record(BuildConfig.VERSION_NAME)
        AppContextHolder.initialize(this)
        readAhead()
        FaviconLoader.initialize(this)
        ContentBlocking.start(this)
        SitePermissions.start(this)
        SiteTranslationRulesStore.start(this)
        // Also told while the history is still being read, off the main thread.
        BrowserHistory.onForget = { sites -> Handler(Looper.getMainLooper()).post { Engine.rememberSites(this, sites) } }
        BrowserHistory.start(this)
        ClosedPages.start(this)
        BrowserDownloadHistory.start(this)
        BrowserDownloadCentre.init(this)
        ImageSearchPictures.clearLeftovers(this)
        SupporterStore.shared(this).start()
        DesktopSync.clearLeftovers(this)
    }

    private fun isMainProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault(packageName)
        }
        return ':' !in name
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
