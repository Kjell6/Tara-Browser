package de.kjell.zencompanion.ui.screens

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.ui.theme.LocalZenColors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Covers the web view when a page can't load. The address bar and the
 * footer stay, so a typo can be fixed in place. Offline waits for the
 * network to come back and then retries once by itself.
 */
@Composable
internal fun BrowserErrorPanel(
    error: BrowserPageError,
    host: String,
    isLoading: Boolean,
    onRetry: () -> Unit,
    /**
     * Only a certificate error and a site with no HTTPS offer a way past,
     * after a confirmation.
     */
    onVisitAnyway: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    var confirmingVisit by remember { mutableStateOf(false) }
    val text = errorText(error, host)
    val actionLabel = when (error) {
        BrowserPageError.INSECURE -> stringResource(R.string.browser_error_insecure_visit_anyway)
        BrowserPageError.HTTPS_UNAVAILABLE -> stringResource(R.string.browser_error_https_unavailable_action)
        else -> null
    }
    // The panel covers the web view, so it takes the page's pull to refresh
    // over: a pull retries the failed address. Its content scrolls inside
    // a box of the panel's own height, so the pull has something to drag.
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = onRetry,
        modifier = modifier
            .fillMaxSize()
            .background(zen.background),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = maxHeight
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().heightIn(min = height)) {
                    // Every failed page is the system browser's one plain
                    // sentence. A certificate error or a site with no HTTPS
                    // leaves a quiet way past it; the page retries by itself
                    // once the network returns.
                    ErrorText(
                        text = text,
                        viewportHeight = height,
                        onRetry = if (error == BrowserPageError.OFFLINE) onRetry else null,
                        actionLabel = actionLabel,
                        onAction = { confirmingVisit = true },
                    )
                }
            }
        }
    }

    if (confirmingVisit && (error == BrowserPageError.INSECURE || error == BrowserPageError.HTTPS_UNAVAILABLE)) {
        val noHttps = error == BrowserPageError.HTTPS_UNAVAILABLE
        AlertDialog(
            onDismissRequest = { confirmingVisit = false },
            title = {
                Text(
                    stringResource(
                        if (noHttps) {
                            R.string.browser_error_https_unavailable_confirm_title
                        } else {
                            R.string.browser_error_insecure_confirm_title
                        },
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (noHttps) {
                            R.string.browser_error_https_unavailable_confirm_message
                        } else {
                            R.string.browser_error_insecure_message
                        },
                        host,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingVisit = false
                        onVisitAnyway()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(
                        stringResource(
                            if (noHttps) {
                                R.string.browser_error_https_unavailable_confirm_button
                            } else {
                                R.string.browser_error_insecure_confirm_button
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingVisit = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

/**
 * The error page as the system browser draws it: one sentence of plain grey
 * system type, centred a fifth of the way down the page. No glyph, no
 * separate heading. Offline waits for the network to come back and retries
 * once by itself.
 */
@Composable
private fun ErrorText(
    text: String,
    viewportHeight: Dp,
    onRetry: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val zen = LocalZenColors.current
    if (onRetry != null) RetryWhenOnline(onRetry)
    val density = LocalDensity.current
    var contentHeight by remember { mutableStateOf(0.dp) }
    // Centre the content at 20% of the page when it fits; tall content starts
    // at the top and makes the scroll view taller instead of moving off-screen.
    val top = maxOf(0.dp, viewportHeight * 0.2f - contentHeight / 2)
    Box(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = top),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .widthIn(max = 484.dp)
                    .padding(horizontal = 32.dp)
                    .onSizeChanged { contentHeight = with(density) { it.height.toDp() } },
            ) {
                Text(
                    text = text,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Normal,
                    color = zen.ink60,
                    textAlign = TextAlign.Center,
                )
                if (actionLabel != null) {
                    TextButton(onClick = onAction, shapes = ButtonDefaults.shapes()) {
                        Text(actionLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun errorText(error: BrowserPageError, host: String): String = when (error) {
    BrowserPageError.OFFLINE -> stringResource(R.string.browser_error_offline_text)
    BrowserPageError.HOST_NOT_FOUND -> stringResource(R.string.browser_error_host_not_found_text, host)
    BrowserPageError.NOT_RESPONDING -> stringResource(R.string.browser_error_not_responding_text, host)
    BrowserPageError.INSECURE -> stringResource(R.string.browser_error_insecure_text, host)
    BrowserPageError.HTTPS_UNAVAILABLE -> stringResource(R.string.browser_error_https_unavailable_text, host)
    BrowserPageError.CRASHED -> stringResource(R.string.browser_error_crashed_text)
}

/**
 * True when Wi-Fi, mobile data or another real network reached the
 * internet. VPNs don't count: Android marks a VPN as validated even after
 * the network under it is gone, so with Tailscale or similar on, airplane
 * mode would read as online.
 */
internal fun hasValidatedNetwork(manager: ConnectivityManager?): Boolean {
    manager ?: return false
    // allNetworks answers right away. Its replacement, a network callback,
    // reports asynchronously, too late for a load that just failed.
    @Suppress("DEPRECATION")
    return manager.allNetworks.any { network ->
        val capabilities = manager.getNetworkCapabilities(network) ?: return@any false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    }
}

/**
 * Calls [onOnline] once a network reaches the internet, including when it
 * came back before the panel appeared. VPNs don't count, as in
 * [hasValidatedNetwork]. No loop: the panel only shows offline while there
 * is no such network.
 */
@Composable
private fun RetryWhenOnline(onOnline: () -> Unit) {
    val context = LocalContext.current
    val retry by rememberUpdatedState(onOnline)
    DisposableEffect(Unit) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val main = Handler(Looper.getMainLooper())
        val pending = AtomicBoolean(true)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (pending.get()) {
                    // Re-checked on the main thread: the panel may have gone
                    // (new page, Go back) after this was posted.
                    main.post { if (pending.getAndSet(false)) retry() }
                }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        manager?.registerNetworkCallback(request, callback)
        onDispose {
            pending.set(false)
            manager?.unregisterNetworkCallback(callback)
        }
    }
}
