package de.kjell.zencompanion.ui.screens

import de.kjell.zencompanion.util.PageTitle
import org.mozilla.geckoview.WebRequestError

/** Why the quick browser shows a panel instead of the page. Same cases as the iOS `BrowserPageError`. */
enum class BrowserPageError { OFFLINE, HOST_NOT_FOUND, NOT_RESPONDING, INSECURE, HTTPS_UNAVAILABLE, CRASHED }

/**
 * The panel for a main-frame load that failed, or null when the failure
 * needs none. A lookup fails the same way whether the network is down or the
 * host doesn't exist, so [isOnline] tells them apart. [errorCode] is one of
 * [WebRequestError]'s.
 */
internal fun pageErrorFor(
    errorCode: Int,
    isOnline: Boolean,
    upgraded: Boolean = false,
): BrowserPageError? {
    if (errorCode == WebRequestError.ERROR_OFFLINE) return BrowserPageError.OFFLINE
    // A site that doesn't answer on HTTPS, or fails the handshake, has none.
    // A missing host and no network read as they always do.
    if (upgraded && isOnline && errorCode in NO_HTTPS_ERRORS) return BrowserPageError.HTTPS_UNAVAILABLE
    return when (errorCode) {
        WebRequestError.ERROR_UNKNOWN_HOST ->
            if (isOnline) BrowserPageError.HOST_NOT_FOUND else BrowserPageError.OFFLINE
        WebRequestError.ERROR_SECURITY_SSL,
        WebRequestError.ERROR_SECURITY_BAD_CERT,
        WebRequestError.ERROR_BAD_HSTS_CERT,
        // A site known for malware or phishing.
        WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI,
        WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI,
        WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI,
        WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI,
        -> BrowserPageError.INSECURE
        // An address for another app; whoever opened it says so.
        WebRequestError.ERROR_UNKNOWN_PROTOCOL -> null
        // The engine shows nothing of its own, so every other failure says so here.
        else -> if (isOnline) BrowserPageError.NOT_RESPONDING else BrowserPageError.OFFLINE
    }
}

/** What "Go back" on the panel does. */
enum class BrowserErrorExit {
    /** The failed load never replaced the page underneath: show it again. */
    REVEAL,
    GO_BACK,

    /** Nothing to go back to: close the browser. */
    DISMISS,
}

internal fun browserErrorExit(currentUrl: String?, failedUrl: String?, canGoBack: Boolean): BrowserErrorExit = when {
    !currentUrl.isNullOrEmpty() && currentUrl != failedUrl && !PageTitle.sameDocument(currentUrl, failedUrl) ->
        BrowserErrorExit.REVEAL
    canGoBack -> BrowserErrorExit.GO_BACK
    else -> BrowserErrorExit.DISMISS
}

private val NO_HTTPS_ERRORS = setOf(
    WebRequestError.ERROR_CONNECTION_REFUSED,
    WebRequestError.ERROR_NET_TIMEOUT,
    WebRequestError.ERROR_NET_RESET,
    WebRequestError.ERROR_NET_INTERRUPT,
    WebRequestError.ERROR_SECURITY_SSL,
)
