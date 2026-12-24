package de.kjell.zencompanion

import android.app.Application
import android.os.Build
import de.kjell.zencompanion.ui.browser.ImageSearchPictures
import de.kjell.zencompanion.data.AppContextHolder
import de.kjell.zencompanion.data.BrowserDownloadHistory
import de.kjell.zencompanion.data.BrowserHistory
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.data.ContentBlocking
import de.kjell.zencompanion.data.FirstLaunch
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.SiteTranslationRulesStore
import de.kjell.zencompanion.favicon.FaviconLoader
import de.kjell.zencompanion.ui.browser.BrowserDownloadCentre
import java.io.File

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
        FaviconLoader.initialize(this)
        ContentBlocking.start(this)
        SitePermissions.start(this)
        SiteTranslationRulesStore.start(this)
        BrowserHistory.start(this)
        ClosedPages.start(this)
        BrowserDownloadHistory.start(this)
        BrowserDownloadCentre.init(this)
        ImageSearchPictures.clearLeftovers(this)
    }

    private fun isMainProcess(): Boolean {
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault(packageName)
        }
        return ':' !in name
    }
}
