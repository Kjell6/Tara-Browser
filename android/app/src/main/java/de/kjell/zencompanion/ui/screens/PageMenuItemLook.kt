package de.kjell.zencompanion.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.PageMenuEntry
import de.kjell.zencompanion.data.PageMenuExtension
import de.kjell.zencompanion.data.PageMenuItem
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.engine.Extension
import de.kjell.zencompanion.ui.sheets.ExtensionIcon

/**
 * How the page menu's entries are named and drawn: the menu itself and its
 * settings page both take it from here. A few names follow what Settings has
 * the entry do.
 */
internal data class PageMenuNames(
    /** How Settings saves a tab to a space. */
    val tabKind: SaveKind,
    /** Where Save can put a page. */
    val bookmarks: Boolean,
    val essentials: Boolean,
    /** The page is an essential already: Save, with nowhere else to put it, takes it out. */
    val isEssential: Boolean = false,
    /** The installed extensions; null until they are known. */
    val extensions: List<Extension>? = null,
) {
    fun extension(entry: PageMenuExtension): Extension? = extensions?.firstOrNull { it.id == entry.id }

    @Composable
    fun name(entry: PageMenuEntry): String = when (entry) {
        is PageMenuItem -> stringResource(title(entry))
        is PageMenuExtension -> extension(entry)?.name ?: stringResource(R.string.extensions_title)
    }

    /** One word for a small tile. An extension has only its name. */
    @Composable
    fun shortName(entry: PageMenuEntry): String =
        if (entry is PageMenuItem) stringResource(shortTitle(entry)) else name(entry)

    /** An extension brings its icon along, in its own colours. */
    @Composable
    fun Icon(entry: PageMenuEntry, tint: Color = LocalContentColor.current) = when (entry) {
        is PageMenuItem -> Icon(icon(entry), contentDescription = null, tint = tint)
        is PageMenuExtension -> ExtensionIcon(extension(entry)?.icon, 24.dp)
    }

    /** What Pin or its other way saves the tab as. */
    fun tabKind(item: PageMenuItem): SaveKind =
        if ((item == PageMenuItem.PIN_OTHER) == (tabKind == SaveKind.PINNED)) SaveKind.NORMAL else SaveKind.PINNED

    fun title(item: PageMenuItem): Int = when (item) {
        PageMenuItem.DOWNLOADS -> R.string.downloads_title
        PageMenuItem.EXTENSIONS -> R.string.extensions_title
        PageMenuItem.SITE_SETTINGS -> R.string.browser_site_settings
        PageMenuItem.DESKTOP_SITE -> R.string.browser_desktop_site
        PageMenuItem.PAGE_ZOOM -> R.string.browser_page_zoom
        PageMenuItem.READER -> R.string.browser_reader
        PageMenuItem.TRANSLATE_PAGE -> R.string.browser_translate_page
        PageMenuItem.KEEP_OPEN -> R.string.kept_keep_open
        PageMenuItem.SPLIT_VIEW -> R.string.page_menu_split_view
        PageMenuItem.FIND -> R.string.browser_find_on_page
        PageMenuItem.SHARE -> R.string.browser_share
        PageMenuItem.SAVE -> when {
            !essentials -> R.string.page_menu_save_bookmarks
            bookmarks -> R.string.page_menu_save_to
            isEssential -> R.string.essentials_remove
            else -> R.string.essentials_add_page
        }
        PageMenuItem.PIN, PageMenuItem.PIN_OTHER ->
            if (tabKind(item) == SaveKind.PINNED) R.string.browser_pin_to_space else R.string.page_menu_save_tab
        PageMenuItem.BLOCK_ADS -> R.string.site_settings_block_ads_trackers
        PageMenuItem.COOKIE_BANNERS -> R.string.browser_cookie_banners
        PageMenuItem.TRANSLATE_SITE -> R.string.browser_translate_site
        PageMenuItem.SEND_TO_DEVICE -> R.string.send_tab_title
        PageMenuItem.TAB_GROUP -> R.string.page_menu_tab_group
        PageMenuItem.FORCE_DARK -> R.string.page_menu_force_dark
        PageMenuItem.HISTORY -> R.string.archive_history
        PageMenuItem.PRINT -> R.string.page_menu_print
    }

    /** One word for a small tile; the entries that never are one keep their title. */
    fun shortTitle(item: PageMenuItem): Int = when (item) {
        PageMenuItem.SITE_SETTINGS -> R.string.page_menu_short_site
        PageMenuItem.DESKTOP_SITE -> R.string.page_menu_short_desktop
        PageMenuItem.TRANSLATE_PAGE -> R.string.page_menu_short_translate
        PageMenuItem.KEEP_OPEN -> R.string.page_menu_short_keep
        PageMenuItem.SPLIT_VIEW -> R.string.page_menu_short_split
        PageMenuItem.FIND -> R.string.browser_find_short
        PageMenuItem.SAVE -> R.string.browser_save_short
        PageMenuItem.PIN, PageMenuItem.PIN_OTHER ->
            if (tabKind(item) == SaveKind.PINNED) R.string.browser_pin_short else R.string.page_menu_short_save_tab
        PageMenuItem.BLOCK_ADS -> R.string.page_menu_short_block_ads
        PageMenuItem.SEND_TO_DEVICE -> R.string.page_menu_short_send
        PageMenuItem.TAB_GROUP -> R.string.page_menu_short_tab_group
        PageMenuItem.FORCE_DARK -> R.string.page_menu_short_dark
        else -> title(item)
    }

    @Composable
    fun icon(item: PageMenuItem): ImageVector = when (item) {
        PageMenuItem.DOWNLOADS -> Icons.Outlined.Download
        PageMenuItem.EXTENSIONS -> Icons.Outlined.Extension
        PageMenuItem.SITE_SETTINGS -> Icons.Outlined.Tune
        PageMenuItem.DESKTOP_SITE -> Icons.Outlined.DesktopWindows
        PageMenuItem.PAGE_ZOOM -> Icons.Outlined.FormatSize
        PageMenuItem.READER -> Icons.Outlined.Description
        PageMenuItem.TRANSLATE_PAGE -> Icons.Outlined.Translate
        PageMenuItem.TRANSLATE_SITE -> Icons.Outlined.Language
        PageMenuItem.KEEP_OPEN -> Icons.Outlined.Anchor
        PageMenuItem.SPLIT_VIEW -> ImageVector.vectorResource(R.drawable.ic_split_view)
        PageMenuItem.FIND -> Icons.Outlined.Search
        PageMenuItem.SHARE -> Icons.Outlined.Share
        PageMenuItem.SAVE -> Icons.Outlined.BookmarkBorder
        PageMenuItem.PIN, PageMenuItem.PIN_OTHER ->
            if (tabKind(item) == SaveKind.PINNED) Icons.Outlined.PushPin else Icons.Outlined.LibraryAdd
        PageMenuItem.BLOCK_ADS -> Icons.Outlined.Shield
        PageMenuItem.COOKIE_BANNERS -> Icons.Outlined.Cookie
        PageMenuItem.SEND_TO_DEVICE -> Icons.Outlined.Devices
        PageMenuItem.TAB_GROUP -> Icons.Outlined.Layers
        PageMenuItem.FORCE_DARK -> Icons.Outlined.DarkMode
        PageMenuItem.HISTORY -> Icons.Outlined.History
        PageMenuItem.PRINT -> Icons.Outlined.Print
    }
}
