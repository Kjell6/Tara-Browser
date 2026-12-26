package de.kjell.zencompanion.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import de.kjell.zencompanion.R
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.ui.components.appShortName

/** The browser the signed-in account belongs to; null while signed out. */
val LocalDesktopBrowser = compositionLocalOf<DesktopBrowser?> { null }

/**
 * The texts that name the desktop browser or explain its settings. They follow
 * the signed-in account; signed out they name no browser, because the reader
 * has not picked one yet. Port of `DesktopSyncText.swift`.
 */
internal object DesktopSyncText {
    /**
     * One text per browser: a new browser adds a parameter, and every text
     * below then asks for its version. Signed out reads like Zen.
     */
    @StringRes
    private fun pick(browser: DesktopBrowser?, @StringRes zen: Int, @StringRes ardia: Int): Int = when (browser) {
        DesktopBrowser.ZEN, null -> zen
        DesktopBrowser.ARDIA -> ardia
    }

    @Composable
    private fun pick(@StringRes zen: Int, @StringRes ardia: Int): String =
        stringResource(pick(LocalDesktopBrowser.current, zen, ardia))

    /** Stands in for the address of a sync without an account. */
    @StringRes
    fun connection(browser: DesktopBrowser): Int? = when (browser) {
        DesktopBrowser.ZEN -> null
        DesktopBrowser.ARDIA -> R.string.settings_account_ardia
    }

    @Composable
    fun disclaimer(browser: DesktopBrowser? = LocalDesktopBrowser.current): String = stringResource(
        when (browser) {
            DesktopBrowser.ZEN -> R.string.affiliation_disclaimer
            DesktopBrowser.ARDIA -> R.string.affiliation_disclaimer_ardia
            null -> R.string.affiliation_disclaimer_any
        },
        appShortName(),
    )

    /** The line under the browser in the picker. */
    @StringRes
    fun howToConnect(browser: DesktopBrowser): Int = when (browser) {
        DesktopBrowser.ZEN -> R.string.desktop_sync_zen_subtitle
        DesktopBrowser.ARDIA -> R.string.desktop_sync_ardia_subtitle
    }

    @Composable
    fun connecting(): String = pick(R.string.spaces_connecting, R.string.spaces_connecting_ardia)

    @Composable
    fun nothingArrived(): String = pick(R.string.sync_zero_body, R.string.sync_zero_body_ardia)

    @Composable
    fun normalTabsOff(): String =
        pick(R.string.settings_save_kind_normal_hint, R.string.settings_save_kind_normal_hint_ardia)

    @StringRes
    fun savedPinnedInstead(browser: DesktopBrowser?): Int =
        pick(browser, R.string.save_fallback_normal_off, R.string.save_fallback_normal_off_ardia)

    @Composable
    fun historyFooter(): String = pick(R.string.activity_history_footer, R.string.activity_history_footer_ardia)

    @Composable
    fun noSendTargets(): String = pick(R.string.send_tab_empty_detail, R.string.send_tab_empty_detail_ardia)

    @Composable
    fun essentialsSource(): String =
        LocalDesktopBrowser.current?.let { stringResource(R.string.essentials_source_desktop, it.displayName) }
            ?: stringResource(R.string.essentials_source_desktop_signed_out)

    /** What a set of essentials belongs to. */
    @Composable
    fun essentialsContainer(): String =
        pick(R.string.essentials_container, R.string.essentials_container_ardia)

    // MARK: Bookmarks

    @Composable
    fun bookmarksTitle(): String =
        LocalDesktopBrowser.current?.let { stringResource(R.string.bookmarks_desktop_title, it.displayName) }
            ?: stringResource(R.string.bookmarks_desktop_title_signed_out)

    @Composable
    fun bookmarksSubtitle(): String = when (LocalDesktopBrowser.current) {
        DesktopBrowser.ZEN -> stringResource(R.string.settings_bookmarks_zen_detail)
        DesktopBrowser.ARDIA -> stringResource(R.string.settings_bookmarks_ardia_detail)
        null -> stringResource(R.string.bookmarks_desktop_subtitle_signed_out)
    }

    @Composable
    fun barOnlyTitle(): String =
        pick(R.string.settings_bookmarks_toolbar_only, R.string.settings_bookmarks_ardia_bar_only)

    @Composable
    fun barOnlySubtitle(): String =
        pick(R.string.settings_bookmarks_toolbar_only_detail, R.string.settings_bookmarks_ardia_bar_only_detail)
}
