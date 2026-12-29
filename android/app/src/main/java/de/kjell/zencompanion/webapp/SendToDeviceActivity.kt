package de.kjell.zencompanion.webapp

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.sync.SendTabProviders
import de.kjell.zencompanion.ui.LocalDesktopBrowser
import de.kjell.zencompanion.ui.sheets.SendToDeviceSheet
import de.kjell.zencompanion.ui.theme.ZenTheme

/** "Send to Device" from the share sheet of a page: the device list, over the page. */
class SendToDeviceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val url = intent.getStringExtra(EXTRA_URL)
        if (url.isNullOrEmpty()) {
            finish()
            return
        }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        setContent {
            ZenTheme {
                val browser = remember { AccountStore.load(applicationContext)?.browser }
                val provider = remember { SendTabProviders.create(applicationContext) }
                CompositionLocalProvider(LocalDesktopBrowser provides browser) {
                    SendToDeviceSheet(
                        provider = provider,
                        url = url,
                        title = title,
                        onDismiss = ::finish,
                        onSent = ::finish,
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_URL = "url"
        private const val EXTRA_TITLE = "title"

        internal fun intent(context: Context, url: String, title: String): Intent =
            Intent(context, SendToDeviceActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)
    }
}
