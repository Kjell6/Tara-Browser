package de.kjell.zencompanion.engine

import androidx.annotation.StringRes
import de.kjell.zencompanion.R
import java.net.URI
import org.mozilla.geckoview.WebExtension.InstallException.ErrorCodes

/** Which websites an extension reaches, from the match patterns it names. */
data class SiteAccess(val everySite: Boolean, val sites: List<Site>) {
    val isEmpty: Boolean get() = !everySite && sites.isEmpty()

    data class Site(val host: String, val withSubdomains: Boolean)

    companion object {
        fun of(patterns: Collection<String>): SiteAccess {
            val hosts = patterns.map(::hostOf)
            return SiteAccess(
                everySite = "*" in hosts,
                sites = hosts.filter { it != "*" && it.isNotEmpty() }
                    .groupBy { it.removePrefix("*.") }
                    .map { (host, all) -> Site(host, withSubdomains = all.any { it.startsWith("*.") }) }
                    .sortedBy { it.host },
            )
        }

        /** `*` for a pattern that reaches every website; empty for one that reaches none. */
        private fun hostOf(pattern: String): String {
            if (pattern == "<all_urls>") return "*"
            val scheme = pattern.substringBefore("://", "")
            if (scheme !in setOf("*", "http", "https", "ws", "wss")) return ""
            val host = pattern.substringAfter("://").substringBefore('/').lowercase()
            // A port belongs to the address, not to what the reader has to know.
            if (host.startsWith("[")) return host.substringBefore(']') + "]"
            return host.substringBeforeLast(':').ifEmpty { host }
        }
    }
}

/** What an extension may do besides reaching websites, in the reader's words. */
object ExtensionPermissions {
    private val TEXTS = mapOf(
        "activeTab" to R.string.extension_permission_active_tab,
        "bookmarks" to R.string.extension_permission_bookmarks,
        "browserSettings" to R.string.extension_permission_browser_settings,
        "browsingData" to R.string.extension_permission_browsing_data,
        "clipboardRead" to R.string.extension_permission_clipboard_read,
        "clipboardWrite" to R.string.extension_permission_clipboard_write,
        "declarativeNetRequest" to R.string.extension_permission_block,
        "declarativeNetRequestFeedback" to R.string.extension_permission_block_feedback,
        "devtools" to R.string.extension_permission_devtools,
        "downloads" to R.string.extension_permission_downloads,
        "downloads.open" to R.string.extension_permission_downloads_open,
        "find" to R.string.extension_permission_find,
        "geolocation" to R.string.extension_permission_geolocation,
        "history" to R.string.extension_permission_history,
        "management" to R.string.extension_permission_management,
        "nativeMessaging" to R.string.extension_permission_native_messaging,
        "notifications" to R.string.extension_permission_notifications,
        "privacy" to R.string.extension_permission_privacy,
        "proxy" to R.string.extension_permission_proxy,
        "sessions" to R.string.extension_permission_sessions,
        "tabs" to R.string.extension_permission_tabs,
        "topSites" to R.string.extension_permission_top_sites,
        "userScripts" to R.string.extension_permission_user_scripts,
        "webNavigation" to R.string.extension_permission_web_navigation,
    )

    private val DATA = mapOf(
        "authenticationInfo" to R.string.extension_data_authentication,
        "bookmarksInfo" to R.string.extension_data_bookmarks,
        "browsingActivity" to R.string.extension_data_browsing,
        "financialAndPaymentInfo" to R.string.extension_data_financial,
        "healthInfo" to R.string.extension_data_health,
        "locationInfo" to R.string.extension_data_location,
        "personalCommunications" to R.string.extension_data_communications,
        "personallyIdentifyingInfo" to R.string.extension_data_identity,
        "searchTerms" to R.string.extension_data_search,
        "technicalAndInteraction" to R.string.extension_data_technical,
        "websiteActivity" to R.string.extension_data_website_activity,
        "websiteContent" to R.string.extension_data_website_content,
    )

    /** Null for one that needs no word: the engine asks nobody about it either. */
    @StringRes
    fun textOf(permission: String): Int? = TEXTS[permission]

    /** The kinds of data the developer says leave the phone. */
    @StringRes
    fun dataTextOf(kind: String): Int? = DATA[kind]
}

/** Firefox Add-ons, the one website that can add extensions. */
object ExtensionStore {
    const val HOST = "addons.mozilla.org"
    const val HOME = "https://$HOST/android/"

    /** Whether an extension's file at [address] is the store's own. */
    fun isFrom(address: String?): Boolean {
        val uri = address?.let { runCatching { URI(it) }.getOrNull() } ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(HOST, ignoreCase = true) &&
            uri.port in setOf(-1, 443) &&
            uri.userInfo == null
    }
}

/** The file a `file:` address stands for; null for any other address. */
internal fun localPath(address: String?): String? {
    val uri = address?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    return uri.path?.takeIf { uri.scheme.equals("file", ignoreCase = true) && uri.host.isNullOrEmpty() }
}

/** Why an extension could not be added or updated. */
enum class ExtensionFailure(@StringRes val text: Int) {
    OFFLINE(R.string.extension_error_offline),
    BROKEN(R.string.extension_error_broken),
    UNSIGNED(R.string.extension_error_unsigned),
    BLOCKED(R.string.extension_error_blocked),
    INCOMPATIBLE(R.string.extension_error_incompatible),
    NOT_AN_EXTENSION(R.string.extension_error_not_an_extension),
    NOT_FROM_STORE(R.string.extension_error_not_from_store),
    OTHER_EXTENSION(R.string.extension_error_other_extension),
    PRIVATE_TABS(R.string.extension_error_private_tabs),
    PRIVATE_STORE(R.string.extension_error_private_store),
    TIMEOUT(R.string.extension_error_timeout),
    OTHER(R.string.extension_error_other);

    companion object {
        /**
         * Null when the reader said no: that is an answer, not a failure. Neither is
         * one the extension puts off: it comes a moment later, or with the next start.
         */
        fun of(code: Int): ExtensionFailure? = when (code) {
            ErrorCodes.ERROR_USER_CANCELED, ErrorCodes.ERROR_POSTPONED -> null
            ErrorCodes.ERROR_NETWORK_FAILURE -> OFFLINE
            ErrorCodes.ERROR_INCORRECT_HASH,
            ErrorCodes.ERROR_CORRUPT_FILE,
            ErrorCodes.ERROR_FILE_ACCESS,
            ErrorCodes.ERROR_INCORRECT_ID,
            ErrorCodes.ERROR_UNEXPECTED_ADDON_VERSION,
            -> BROKEN
            ErrorCodes.ERROR_SIGNEDSTATE_REQUIRED -> UNSIGNED
            ErrorCodes.ERROR_BLOCKLISTED, ErrorCodes.ERROR_SOFT_BLOCKED -> BLOCKED
            ErrorCodes.ERROR_INCOMPATIBLE -> INCOMPATIBLE
            ErrorCodes.ERROR_UNEXPECTED_ADDON_TYPE, ErrorCodes.ERROR_UNSUPPORTED_ADDON_TYPE -> NOT_AN_EXTENSION
            ErrorCodes.ERROR_INVALID_DOMAIN -> NOT_FROM_STORE
            else -> OTHER
        }
    }
}
