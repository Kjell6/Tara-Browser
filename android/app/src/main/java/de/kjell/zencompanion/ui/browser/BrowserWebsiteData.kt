package de.kjell.zencompanion.ui.browser

import android.content.Context
import de.kjell.zencompanion.data.SitePermissions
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
