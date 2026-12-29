package de.kjell.zencompanion.ui.screens

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.IndeterminateCheckBox
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.ui.sheets.title
import de.kjell.zencompanion.ui.sheets.ExtensionButtons
import de.kjell.zencompanion.ui.sheets.badge
import de.kjell.zencompanion.ui.sheets.rememberExtensionTap
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.LocalZenListRowSize
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenListRowSize
import de.kjell.zencompanion.ui.theme.ZenListSectionLabel
import de.kjell.zencompanion.ui.theme.ZenSwitchListItem
import de.kjell.zencompanion.ui.theme.ZenTile
import de.kjell.zencompanion.ui.theme.ZenListSegmentGap
import de.kjell.zencompanion.ui.theme.ZenTileRows
import de.kjell.zencompanion.ui.theme.zenTileColor
import de.kjell.zencompanion.ui.theme.zenTileSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import de.kjell.zencompanion.ui.theme.ZenListCardShape
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.BrowserSettings
import de.kjell.zencompanion.data.ContentBlockingSettings
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.data.PageMenuEntry
import de.kjell.zencompanion.data.PageMenuExtension
import de.kjell.zencompanion.data.PageMenuItem
import de.kjell.zencompanion.data.PageMenuLayout
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.SitePermission
import de.kjell.zencompanion.data.SitePermissionChoice
import de.kjell.zencompanion.data.SitePermissionStore
import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.data.SiteTranslationRules
import de.kjell.zencompanion.data.blockingSiteKey
import de.kjell.zencompanion.data.certificateHostKey
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.ui.browser.LocalLinkSheet
import de.kjell.zencompanion.ui.browser.MiniBrowserViewModel
import de.kjell.zencompanion.ui.browser.MiniBrowserViewModel.State.MenuPage
import de.kjell.zencompanion.ui.browser.MiniBrowserZoom
import de.kjell.zencompanion.ui.browser.translation.PageTranslationState
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import de.kjell.zencompanion.ui.theme.rememberAnchoredMenuPositionProvider

/** How long Site Settings takes to push in or out, and the sheet to follow. */
private const val MenuPushMs = 280

private val MenuGroupGap = 10.dp

/**
 * The menu's rows, tighter than a settings page's so the sheet leaves more of
 * the page in view, but with a little air over the 48 dp touch target.
 */
internal val MenuRowHeight = 50.dp
private val MenuRowSize = ZenListRowSize(minHeight = MenuRowHeight, verticalPadding = 9.dp)

/** A wide tile. */
internal val DestinationTileHeight = 52.dp

/** The zoom row: its buttons are a touch target high already. */
private val ZoomRowSize = ZenListRowSize(minHeight = MenuRowHeight, verticalPadding = 0.dp)

/** The two categories Site Settings' one "Block ads and trackers" switch drives. */
private val AdsAndTrackers = listOf(BlockCategory.ADS, BlockCategory.TRACKERS)

/**
 * The page menu: a Material 3 sheet that slides up out of the browser's bar
 * and rests on it. The bar's own buttons stay below, unchanged and usable; the
 * page above is dimmed (see the screen). Drag the handle down, tap the page or
 * press Back to close it. Site Settings and Extensions push in from the side
 * and the sheet grows or shrinks to them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowserPageMenu(
    state: MiniBrowserViewModel.State,
    viewModel: MiniBrowserViewModel,
    /** The page's host: null without a page, when Site Settings cannot open. */
    host: String?,
    blockingSettings: ContentBlockingSettings,
    /** Block ads and trackers together: one site switch, two overrides. */
    onAdsTrackersChange: (Boolean) -> Unit,
    onCookieBannersChange: (Boolean) -> Unit,
    permissions: SitePermissionStore,
    translationRules: SiteTranslationRules,
    canTranslatePage: Boolean,
    onTranslationRuleChange: (SiteTranslationRule) -> Unit,
    signedIn: Boolean,
    canPin: Boolean,
    /** Signed in with spaces: the Pin tile is there (enabled by [canPin]). */
    pinAvailable: Boolean = false,
    onFind: () -> Unit,
    onShare: () -> Unit,
    /** Null where the page cannot go to another device. */
    onSendToDevice: (() -> Unit)?,
    onOpenDownloads: () -> Unit,
    extras: PageMenuExtras,
    /** Null while no extension could do anything here: none is on, or the page is private. */
    onManageExtensions: (() -> Unit)?,
    onPin: (SaveKind) -> Unit,
    /** "Add to Essentials": the row is on and shows the custom set. */
    canAddEssential: Boolean = false,
    isEssential: Boolean = false,
    essentialsFull: Boolean = false,
    onToggleEssential: () -> Unit = {},
    translation: PageTranslationState,
    onTranslateRow: () -> Unit,
    onDismiss: () -> Unit,
    onOpenPage: (MenuPage) -> Unit,
    onBackToMenu: () -> Unit,
    /**
     * A split's address and navigation, for which its bar has no room: under
     * the scrolling rows, always in reach, nearest the bar.
     */
    addressRow: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    /** The active tab is a split: its card offers Swap and Separate Tabs. */
    splitActive: Boolean = false,
    /** Whether the tab is kept open; null hides the row. */
    keepOpen: Boolean? = null,
    onToggleKeepOpen: () -> Unit = {},
    onSplitView: () -> Unit = {},
    onSwapSplit: () -> Unit = {},
    onSeparateSplit: () -> Unit = {},
) {
    val density = LocalDensity.current
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val dismissDistance = with(density) { 96.dp.toPx() }
    val page = when (state.menuPage) {
        MenuPage.SITE_SETTINGS -> if (host != null) MenuPage.SITE_SETTINGS else MenuPage.MAIN
        MenuPage.EXTENSIONS -> if (onManageExtensions != null) MenuPage.EXTENSIONS else MenuPage.MAIN
        else -> state.menuPage
    }
    val context = LocalContext.current
    // Settings can open over the menu, from a widget: the menu follows it.
    val layout by rememberSetting(BrowserSettings.KEY_PAGE_MENU_LAYOUT, BrowserSettings::getPageMenuLayout)
    val saveKind by rememberSetting(BrowserSettings.KEY_SAVE_KIND, BrowserSettings::getSaveKind)
    val names = PageMenuNames(
        // Without the capability every save lands as a pin, whatever the
        // setting says.
        tabKind = saveKind.takeIf { viewModel.allowsNormalTabs } ?: SaveKind.PINNED,
        bookmarks = viewModel.canBookmark,
        essentials = canAddEssential,
        isEssential = isEssential,
        extensions = Extensions.installed.collectAsState().value,
    )
    val entries = PageMenuEntries(
        layout = layout,
        names = names,
        state = state,
        viewModel = viewModel,
        host = host,
        blockingSettings = blockingSettings,
        onAdsTrackersChange = onAdsTrackersChange,
        onCookieBannersChange = onCookieBannersChange,
        translationRules = translationRules,
        onTranslationRuleChange = onTranslationRuleChange,
        siteHasAnswers = host != null && hasSiteAnswers(host, permissions),
        canTranslatePage = canTranslatePage,
        showsExtensions = onManageExtensions != null,
        // The link sheet's page is no tab yet.
        isTab = LocalLinkSheet.current == null,
        canPin = canPin,
        pinAvailable = pinAvailable,
        saveTile = rememberSaveTile(
            state = state,
            viewModel = viewModel,
            canAddEssential = canAddEssential,
            isEssential = isEssential,
            essentialsFull = essentialsFull,
            onToggleEssential = onToggleEssential,
        ),
        translation = translation,
        splitActive = splitActive,
        keepOpen = keepOpen,
        onFind = onFind,
        onShare = onShare,
        onSendToDevice = onSendToDevice,
        onOpenDownloads = onOpenDownloads,
        extras = extras,
        onOpenPage = onOpenPage,
        onPin = onPin,
        onTranslateRow = onTranslateRow,
        onDismiss = onDismiss,
        onToggleKeepOpen = onToggleKeepOpen,
        onSplitView = onSplitView,
        onSwapSplit = onSwapSplit,
        onSeparateSplit = onSeparateSplit,
    )
    Surface(
        shape = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp),
        ),
        color = LocalZenColors.current.grouped,
        modifier = modifier
            .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
            .fillMaxWidth()
            .graphicsLayer { translationY = dragOffset }
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { delta ->
                    dragOffset = (dragOffset + delta).coerceAtLeast(0f)
                },
                onDragStopped = {
                    if (dragOffset > dismissDistance) onDismiss() else dragOffset = 0f
                },
            ),
    ) {
        Column {
            // Material's handle with less air around it than its own 22 dp.
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(vertical = 10.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
            )
            AnimatedContent(
                targetState = page,
                modifier = Modifier.weight(1f, fill = false),
                transitionSpec = {
                    // Forward pushes in from the end, back returns from the start.
                    val dir = if (targetState != MenuPage.MAIN) 1 else -1
                    (slideInHorizontally(tween(MenuPushMs)) { it * dir } + fadeIn(tween(MenuPushMs)))
                        .togetherWith(
                            slideOutHorizontally(tween(MenuPushMs)) { -it * dir / 3 } +
                                fadeOut(tween(MenuPushMs / 2)),
                        )
                        .using(SizeTransform(clip = true) { _, _ -> tween(MenuPushMs) })
                },
                contentAlignment = Alignment.BottomCenter,
                label = "menuPage",
            ) { shown -> CompositionLocalProvider(LocalZenListRowSize provides MenuRowSize) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                ) {
                    if (shown == MenuPage.SITE_SETTINGS && host != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(MenuGroupGap)) {
                            MenuPageHeader(
                                stringResource(R.string.browser_site_settings), blockingSiteKey(host), onBackToMenu,
                            )
                            entries.Cards(PageMenuLayout.Zone.SITE)
                            SiteControls(host = host, permissions = permissions)
                        }
                    } else if (shown == MenuPage.EXTENSIONS) {
                        ExtensionsPage(
                            onDismiss = onDismiss,
                            onManage = { onManageExtensions?.invoke() },
                            onBack = onBackToMenu,
                        )
                    } else {
                        // Opening the menu re-reads the active source: the
                        // setting, or the Zen tree, may have changed since the
                        // page loaded.
                        LaunchedEffect(Unit) { viewModel.refreshBookmarkState() }
                        Column(verticalArrangement = Arrangement.spacedBy(MenuGroupGap)) {
                            entries.Tiles(PageMenuLayout.Zone.TOP)
                            entries.Cards(PageMenuLayout.Zone.MAIN)
                            entries.Tiles(PageMenuLayout.Zone.BOTTOM)
                        }
                    }
                }
            } }
            if (addressRow != null) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) { addressRow() }
            }
        }
    }
}

/** What the entries that start under Not Shown need from the browser. */
internal class PageMenuExtras(
    /** Null where the page is no tab. */
    val tabGroup: MenuTabGroup?,
    /** The switch in Settings, not one of the page's own. */
    val forceDark: Boolean,
    val onForceDarkChange: (Boolean) -> Unit,
    val onOpenHistory: () -> Unit,
    val canPrint: Boolean,
    val onPrint: () -> Unit,
)

/** The tab's group, and the ones it can go to. */
internal class MenuTabGroup(
    val inGroup: Boolean,
    /** The newest first. */
    val groups: List<OpenTabGroup>,
    /** Into the group, or into a new one for null. */
    val onJoin: (OpenTabGroup?) -> Unit,
    val onLeave: () -> Unit,
)

/** A value from the browser's settings that follows changes made while it is on screen. */
@Composable
private fun <T> rememberSetting(key: String, read: (Context) -> T): State<T> {
    val context = LocalContext.current
    val value = remember { mutableStateOf(read(context)) }
    DisposableEffect(key) {
        val settings = context.getSharedPreferences(BrowserSettings.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key) value.value = read(context)
        }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

/**
 * The menu's entries on this page: which have something to do here, and each
 * as a row or a tile, wherever [layout] has it. Both pages of the menu are
 * drawn from this one list.
 */
private class PageMenuEntries(
    private val layout: PageMenuLayout,
    private val names: PageMenuNames,
    private val state: MiniBrowserViewModel.State,
    private val viewModel: MiniBrowserViewModel,
    private val host: String?,
    private val blockingSettings: ContentBlockingSettings,
    private val onAdsTrackersChange: (Boolean) -> Unit,
    private val onCookieBannersChange: (Boolean) -> Unit,
    private val translationRules: SiteTranslationRules,
    private val onTranslationRuleChange: (SiteTranslationRule) -> Unit,
    /** The site was given an answer or an exception that Site Settings shows. */
    private val siteHasAnswers: Boolean,
    private val canTranslatePage: Boolean,
    private val showsExtensions: Boolean,
    private val isTab: Boolean,
    private val canPin: Boolean,
    /** Signed in with spaces: Pin is there (enabled by [canPin]). */
    private val pinAvailable: Boolean,
    private val saveTile: ZenTile?,
    private val translation: PageTranslationState,
    private val splitActive: Boolean,
    private val keepOpen: Boolean?,
    private val onFind: () -> Unit,
    private val onShare: () -> Unit,
    private val onSendToDevice: (() -> Unit)?,
    private val onOpenDownloads: () -> Unit,
    private val extras: PageMenuExtras,
    private val onOpenPage: (MenuPage) -> Unit,
    private val onPin: (SaveKind) -> Unit,
    private val onTranslateRow: () -> Unit,
    private val onDismiss: () -> Unit,
    private val onToggleKeepOpen: () -> Unit,
    private val onSplitView: () -> Unit,
    private val onSwapSplit: () -> Unit,
    private val onSeparateSplit: () -> Unit,
) {
    /** What is false here takes no room, wherever the layout has it. */
    private fun isOffered(item: PageMenuEntry): Boolean = when (item) {
        is PageMenuExtension -> showsExtensions && names.extension(item)?.isOn == true
        PageMenuItem.DOWNLOADS, PageMenuItem.DESKTOP_SITE, PageMenuItem.PAGE_ZOOM,
        PageMenuItem.READER, PageMenuItem.FIND, PageMenuItem.SHARE,
        -> true
        PageMenuItem.EXTENSIONS -> showsExtensions
        // A page without a web host, such as an extension's options, has no
        // settings of its own. With every entry moved to the menu, the page is
        // there only for what this site was granted.
        PageMenuItem.SITE_SETTINGS ->
            host != null && (siteHasAnswers || layout.items(PageMenuLayout.Zone.SITE).any(::isOffered))
        PageMenuItem.TRANSLATE_PAGE -> canTranslatePage
        PageMenuItem.KEEP_OPEN -> isTab && keepOpen != null
        PageMenuItem.SPLIT_VIEW -> isTab
        PageMenuItem.SAVE -> saveTile != null
        PageMenuItem.PIN -> pinAvailable
        PageMenuItem.PIN_OTHER -> pinAvailable && viewModel.allowsNormalTabs
        PageMenuItem.BLOCK_ADS, PageMenuItem.COOKIE_BANNERS -> host != null
        PageMenuItem.TRANSLATE_SITE -> host != null && canTranslatePage
        PageMenuItem.SEND_TO_DEVICE -> onSendToDevice != null
        PageMenuItem.TAB_GROUP -> isTab && extras.tabGroup != null
        PageMenuItem.HISTORY -> isTab
        PageMenuItem.FORCE_DARK, PageMenuItem.PRINT -> true
    }

    /** The zone's cards, without the entries this page has no use for. */
    @Composable
    fun Cards(zone: PageMenuLayout.Zone) {
        for (group in layout.groups(zone)) {
            val items = group.filter(::isOffered)
            if (items.isEmpty()) continue
            key(items.first()) {
                ZenListGroup { items.forEach { item -> key(item) { Row(item) } } }
            }
        }
    }

    /** Up to two tiles are wide; more are one connected block of small ones. */
    @Composable
    fun Tiles(zone: PageMenuLayout.Zone) {
        val items = layout.items(zone).filter(::isOffered)
        if (items.isEmpty()) return
        if (PageMenuLayout.tilesAreWide(items.size)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item -> key(item) { WideTile(tile(item, name(item))) } }
            }
            return
        }
        val tiles = items.map { key(it) { tile(it, shortName(it)) } }
        var next = 0
        ZenTileRows(PageMenuLayout.tileRows(tiles.size).map { count -> tiles.subList(next, next + count).also { next += count } })
    }

    /** What a tap on Translate does right now. */
    private val translateTitle: Int
        get() = when {
            translation is PageTranslationState.Translated -> R.string.browser_translate_original
            translation.isBusy -> R.string.browser_translate_cancel
            else -> R.string.browser_translate_page
        }

    @Composable
    private fun name(item: PageMenuEntry): String =
        if (item == PageMenuItem.TRANSLATE_PAGE) stringResource(translateTitle) else names.name(item)

    @Composable
    private fun shortName(item: PageMenuEntry): String = when {
        item != PageMenuItem.TRANSLATE_PAGE -> names.shortName(item)
        translation is PageTranslationState.Translated -> stringResource(R.string.page_menu_short_original)
        translation.isBusy -> stringResource(R.string.common_cancel)
        else -> names.shortName(item)
    }

    private fun closing(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }

    // The pair's one switch: usable when Settings leaves either category on.
    // On when any category that is on in Settings is still on for this site, so
    // a site that turned off only the ads it can turn off reads off.
    private val blockingEnabled get() = AdsAndTrackers.any { blockingSettings.isOn(it) }
    private val blockingOn
        get() = AdsAndTrackers.any { host != null && blockingSettings.isOn(it) && blockingSettings.isOn(it, host) }

    /** Same as iOS: off while the article is being read or no page shows. */
    private val readerEnabled get() = !state.readerLoading && state.currentUrl.isNotEmpty()

    private val splitEnabled get() = state.currentUrl.isNotEmpty() && state.pageError == null

    @Composable
    private fun Row(item: PageMenuEntry) = when (item) {
        is PageMenuItem -> Row(item)
        is PageMenuExtension -> names.extension(item)?.let { extension ->
            val tap = rememberExtensionTap(extension)
            ZenListItem(
                headline = extension.name,
                singleLine = true,
                enabled = tap.isEnabled,
                onClick = closing(tap::perform),
                leadingContent = { names.Icon(item) },
                trailingContent = tap.badge(),
            )
        } ?: Unit
    }

    @Composable
    private fun Row(item: PageMenuItem) {
        val title = stringResource(names.title(item))
        val icon = names.icon(item)
        when (item) {
            PageMenuItem.DOWNLOADS -> MenuRow(icon, title, closing(onOpenDownloads))
            PageMenuItem.EXTENSIONS ->
                MenuRow(icon, title, { onOpenPage(MenuPage.EXTENSIONS) }, trailing = chevron())
            PageMenuItem.SITE_SETTINGS ->
                MenuRow(icon, title, { onOpenPage(MenuPage.SITE_SETTINGS) }, trailing = chevron())
            // Desktop site and zoom are per tab.
            PageMenuItem.DESKTOP_SITE -> ZenSwitchListItem(
                headline = title,
                checked = state.requestsDesktopSite,
                onCheckedChange = { viewModel.toggleDesktopSite() },
                icon = icon,
            )
            // The menu stays open while the zoom moves, so each step shows on
            // the page above.
            PageMenuItem.PAGE_ZOOM -> CompositionLocalProvider(LocalZenListRowSize provides ZoomRowSize) {
                ZenListItem(
                    headline = title,
                    leadingContent = { Icon(icon, contentDescription = null) },
                    trailingContent = {
                        ZoomStepper(
                            zoom = state.pageZoom,
                            onZoomIn = viewModel::zoomIn,
                            onZoomOut = viewModel::zoomOut,
                            onReset = viewModel::resetPageZoom,
                        )
                    },
                )
            }
            PageMenuItem.READER -> MenuRow(
                icon, title, viewModel::toggleReader,
                trailing = when {
                    state.readerLoading -> busy()
                    state.readerArticle != null -> check()
                    else -> null
                },
                enabled = readerEnabled,
            )
            PageMenuItem.TRANSLATE_PAGE -> MenuRow(
                icon,
                stringResource(translateTitle),
                onTranslateRow,
                trailing = when {
                    translation.isBusy -> busy()
                    translation is PageTranslationState.Translated -> check()
                    else -> null
                },
            )
            PageMenuItem.KEEP_OPEN -> MenuRow(
                icon, title, closing(onToggleKeepOpen),
                trailing = if (keepOpen == true) check(stringResource(R.string.kept_kept_open)) else null,
            )
            PageMenuItem.SPLIT_VIEW -> if (splitActive) {
                // Two segments of the card, so two rows with its gap between them.
                Column(verticalArrangement = Arrangement.spacedBy(ZenListSegmentGap)) {
                    MenuRow(Icons.Outlined.SwapHoriz, SplitViewText.swap, closing(onSwapSplit))
                    MenuRow(
                        ImageVector.vectorResource(R.drawable.ic_split_view_separate),
                        SplitViewText.separateTabs, closing(onSeparateSplit),
                    )
                }
            } else {
                MenuRow(icon, title, closing(onSplitView), enabled = splitEnabled)
            }
            PageMenuItem.FIND -> MenuRow(icon, title, onFind)
            PageMenuItem.SHARE -> MenuRow(icon, title, onShare)
            PageMenuItem.SAVE -> saveTile?.let { save ->
                Box {
                    MenuRow(icon, title, save.onClick, enabled = save.enabled)
                    save.anchored?.invoke()
                }
            }
            PageMenuItem.PIN, PageMenuItem.PIN_OTHER ->
                MenuRow(icon, title, { onPin(names.tabKind(item)) }, enabled = canPin)
            PageMenuItem.BLOCK_ADS -> {
                val blockedCount by viewModel.blockedCount.collectAsState()
                ZenSwitchListItem(
                    headline = title,
                    checked = blockingOn,
                    onCheckedChange = onAdsTrackersChange,
                    enabled = blockingEnabled,
                    icon = icon,
                    supportingText = when {
                        !blockingEnabled -> stringResource(R.string.blocking_off_in_settings)
                        blockedCount > 0 -> stringResource(R.string.site_settings_blocked, blockedCount)
                        else -> null
                    },
                )
            }
            PageMenuItem.COOKIE_BANNERS -> CookieBannerRow(icon, title)
            PageMenuItem.TRANSLATE_SITE -> TranslateSiteRow(icon, title)
            PageMenuItem.SEND_TO_DEVICE -> onSendToDevice?.let { MenuRow(icon, title, closing(it)) }
            PageMenuItem.TAB_GROUP -> extras.tabGroup?.let { group ->
                if (group.inGroup) {
                    MenuRow(icon, stringResource(R.string.page_menu_tab_group_leave), closing(group.onLeave))
                } else {
                    val tile = tabGroupTile(group, icon, title)
                    Box {
                        MenuRow(icon, title, tile.onClick)
                        tile.anchored?.invoke()
                    }
                }
            }
            PageMenuItem.FORCE_DARK -> ZenSwitchListItem(
                headline = title,
                checked = extras.forceDark,
                onCheckedChange = extras.onForceDarkChange,
                icon = icon,
            )
            PageMenuItem.HISTORY -> MenuRow(icon, title, closing(extras.onOpenHistory))
            PageMenuItem.PRINT -> MenuRow(icon, title, closing(extras.onPrint), enabled = extras.canPrint)
        }
    }

    @Composable
    private fun CookieBannerRow(icon: ImageVector, title: String) {
        val enabled = blockingSettings.isOn(BlockCategory.COOKIE_BANNERS)
        val on = host != null && blockingSettings.isOn(BlockCategory.COOKIE_BANNERS, host)
        fun name(handled: Boolean) =
            if (handled) blockingSettings.cookieBannerMode.title else R.string.browser_cookie_mode_off
        ChoiceRow(
            icon = icon,
            title = title,
            value = stringResource(if (enabled) name(on) else R.string.blocking_off_in_settings),
            enabled = enabled,
            options = listOf(true, false),
            optionTitle = { stringResource(name(it)) },
            selected = on,
            onSelect = onCookieBannersChange,
        )
    }

    /** The site's own translation rule. */
    @Composable
    private fun TranslateSiteRow(icon: ImageVector, title: String) {
        val site = host ?: return
        var rule by remember(site) { mutableStateOf(translationRules.rule(site)) }
        ChoiceRow(
            icon = icon,
            title = title,
            value = stringResource(rule.title),
            options = SiteTranslationRule.entries,
            optionTitle = { stringResource(it.title) },
            selected = rule,
            onSelect = { option ->
                rule = option
                translationRules.set(site, option)
                onTranslationRuleChange(option)
            },
        )
    }

    /** An entry as a tile. The layout never has one here that needs a row's width. */
    @Composable
    private fun tile(item: PageMenuEntry, label: String): ZenTile = when (item) {
        is PageMenuItem -> tile(item, label)
        is PageMenuExtension -> {
            val tap = rememberExtensionTap(requireNotNull(names.extension(item)))
            ZenTile(
                Icons.Outlined.Extension, label, closing(tap::perform), tap.isEnabled,
                picture = { names.Icon(item) },
            )
        }
    }

    @Composable
    private fun tile(item: PageMenuItem, label: String): ZenTile {
        val icon = names.icon(item)
        return when (item) {
            PageMenuItem.DOWNLOADS -> ZenTile(icon, label, closing(onOpenDownloads))
            PageMenuItem.EXTENSIONS -> ZenTile(icon, label, { onOpenPage(MenuPage.EXTENSIONS) })
            PageMenuItem.SITE_SETTINGS -> ZenTile(icon, label, { onOpenPage(MenuPage.SITE_SETTINGS) })
            PageMenuItem.DESKTOP_SITE ->
                ZenTile(icon, label, { viewModel.toggleDesktopSite() }, checked = state.requestsDesktopSite)
            PageMenuItem.READER ->
                ZenTile(icon, label, viewModel::toggleReader, readerEnabled, checked = state.readerArticle != null)
            PageMenuItem.TRANSLATE_PAGE -> ZenTile(
                icon, label, onTranslateRow,
                checked = translation.isBusy || translation is PageTranslationState.Translated,
            )
            PageMenuItem.KEEP_OPEN -> ZenTile(icon, label, closing(onToggleKeepOpen), checked = keepOpen == true)
            PageMenuItem.SPLIT_VIEW ->
                if (splitActive) splitTile(icon, label) else ZenTile(icon, label, closing(onSplitView), splitEnabled)
            PageMenuItem.FIND -> ZenTile(icon, label, onFind)
            PageMenuItem.SHARE -> ZenTile(icon, label, onShare)
            PageMenuItem.SAVE -> requireNotNull(saveTile).copy(label = label)
            PageMenuItem.PIN, PageMenuItem.PIN_OTHER -> ZenTile(icon, label, { onPin(names.tabKind(item)) }, canPin)
            PageMenuItem.BLOCK_ADS ->
                ZenTile(icon, label, { onAdsTrackersChange(!blockingOn) }, blockingEnabled, checked = blockingOn)
            PageMenuItem.SEND_TO_DEVICE -> ZenTile(icon, label, closing(requireNotNull(onSendToDevice)))
            PageMenuItem.TAB_GROUP -> tabGroupTile(requireNotNull(extras.tabGroup), icon, label)
            PageMenuItem.FORCE_DARK ->
                ZenTile(icon, label, { extras.onForceDarkChange(!extras.forceDark) }, checked = extras.forceDark)
            PageMenuItem.HISTORY -> ZenTile(icon, label, closing(extras.onOpenHistory))
            PageMenuItem.PRINT -> ZenTile(icon, label, closing(extras.onPrint), extras.canPrint)
            PageMenuItem.PAGE_ZOOM, PageMenuItem.COOKIE_BANNERS, PageMenuItem.TRANSLATE_SITE ->
                error("$item needs a row")
        }
    }

    /** Opens a menu of the groups, or of the way out of the tab's own. */
    @Composable
    private fun tabGroupTile(group: MenuTabGroup, icon: ImageVector, label: String): ZenTile {
        var open by remember { mutableStateOf(false) }
        fun choose(action: () -> Unit) {
            open = false
            closing(action)()
        }
        return ZenTile(
            icon = icon,
            label = label,
            onClick = { open = true },
            checked = group.inGroup,
            anchored = {
                ZenMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    positionProvider = rememberAnchoredMenuPositionProvider(),
                ) {
                    ZenMenuGroup(index = 0, count = 1) {
                        if (group.inGroup) {
                            ZenMenuItem(
                                text = { Text(stringResource(R.string.group_remove)) },
                                onClick = { choose(group.onLeave) },
                                index = 0,
                                count = 1,
                                leadingIcon = { Icon(Icons.Outlined.LayersClear, contentDescription = null) },
                            )
                        } else {
                            val count = group.groups.size + 1
                            ZenMenuItem(
                                text = { Text(stringResource(R.string.group_new)) },
                                onClick = { choose { group.onJoin(null) } },
                                index = 0,
                                count = count,
                                leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                            )
                            group.groups.forEachIndexed { index, existing ->
                                ZenMenuItem(
                                    text = { Text(existing.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    onClick = { choose { group.onJoin(existing) } },
                                    index = index + 1,
                                    count = count,
                                    leadingIcon = { Icon(icon, contentDescription = null) },
                                )
                            }
                        }
                    }
                }
            },
        )
    }

    /** A split has two things to do and the tile one place: it opens a menu. */
    @Composable
    private fun splitTile(icon: ImageVector, label: String): ZenTile {
        var open by remember { mutableStateOf(false) }
        return ZenTile(
            icon = icon,
            label = label,
            onClick = { open = true },
            anchored = {
                ZenMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    positionProvider = rememberAnchoredMenuPositionProvider(),
                ) {
                    ZenMenuGroup(index = 0, count = 1) {
                        ZenMenuItem(
                            text = { Text(SplitViewText.swap) },
                            onClick = {
                                open = false
                                closing(onSwapSplit)()
                            },
                            index = 0,
                            count = 2,
                            leadingIcon = { Icon(Icons.Outlined.SwapHoriz, contentDescription = null) },
                        )
                        ZenMenuItem(
                            text = { Text(SplitViewText.separateTabs) },
                            onClick = {
                                open = false
                                closing(onSeparateSplit)()
                            },
                            index = 1,
                            count = 2,
                            leadingIcon = {
                                Icon(
                                    ImageVector.vectorResource(R.drawable.ic_split_view_separate),
                                    contentDescription = null,
                                )
                            },
                        )
                    }
                }
            },
        )
    }
}

/** Back to the menu, and the page's title. */
@Composable
private fun MenuPageHeader(title: String, subtitle: String?, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.browser_back),
            )
        }
        Column(modifier = Modifier.padding(start = 4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The extensions that are on, each with its button. Adding and removing is in Settings. */
@Composable
private fun ExtensionsPage(onDismiss: () -> Unit, onManage: () -> Unit, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(MenuGroupGap)) {
        MenuPageHeader(stringResource(R.string.extensions_title), subtitle = null, onBack = onBack)
        ExtensionButtons(onDismiss)
        ZenListGroup {
            MenuRow(
                icon = Icons.Outlined.Settings,
                title = stringResource(R.string.extensions_manage),
                trailing = chevron(),
                onClick = {
                    onDismiss()
                    onManage()
                },
            )
        }
    }
}

/** Whether Site Settings has an answer or an exception of this site's to show. */
@Composable
private fun hasSiteAnswers(host: String, permissions: SitePermissionStore): Boolean {
    val asked by permissions.asked.collectAsState()
    val certificates by permissions.certificateExceptions.collectAsState()
    return remember(asked, host) { permissions.askedKinds(host).isNotEmpty() } ||
        certificateHostKey(host) in certificates
}

/**
 * What Site Settings shows besides the menu's own entries: the answers this
 * site was given, its certificate exception, and what the page covers. These
 * come and go with the site, so they are not part of the menu's layout.
 */
@Composable
private fun SiteControls(host: String, permissions: SitePermissionStore) {
    val site = blockingSiteKey(host)
    val choices by permissions.choices.collectAsState()
    // Collected so a newly asked kind shows up while the sheet is open.
    val asked by permissions.asked.collectAsState()
    val askedKinds = remember(asked, host) {
        SitePermission.entries.filter { it in permissions.askedKinds(host) }
    }
    // A certificate the reader went past, collected so taking it back hides
    // the row while the sheet is open.
    val certificates by permissions.certificateExceptions.collectAsState()
    val certificateTrusted = certificateHostKey(host) in certificates

    // Only what this site actually asked for.
    if (askedKinds.isNotEmpty()) {
        Column {
            ZenListSectionLabel(stringResource(R.string.site_settings_permissions))
            ZenListGroup {
                askedKinds.forEachIndexed { index, kind ->
                    // A remembered dropdown stays with its kind when the
                    // list gains a row while the sheet is open.
                    key(host, kind) {
                        val current = choices.let { permissions.choice(kind, host) }
                        ChoiceRow(
                            icon = kind.icon,
                            title = stringResource(kind.title),
                            value = stringResource(choiceTitle(current)),
                            options = listOf(null, SitePermissionChoice.ALLOW, SitePermissionChoice.BLOCK),
                            optionTitle = { stringResource(choiceTitle(it)) },
                            selected = current,
                            onSelect = { choice ->
                                permissions.set(choice, listOf(kind), host)
                                if (kind == SitePermission.NOTIFICATIONS) Engine.notificationsChanged(host, choice)
                            },
                        )
                    }
                }
            }
        }
    }

    // The certificate exception the reader gave this site, and the way
    // back: the next visit stops at the error again.
    if (certificateTrusted) {
        Column {
            ZenListSectionLabel(stringResource(R.string.site_settings_security))
            ZenListGroup {
                MenuRow(
                    icon = Icons.Outlined.GppMaybe,
                    title = stringResource(R.string.site_settings_certificate_exception),
                    trailing = { Text(stringResource(R.string.site_settings_certificate_forget)) },
                    onClick = { permissions.forgetCertificate(host) },
                )
            }
        }
    }

    // What these switches cover, and where the global ones live.
    Text(
        text = stringResource(R.string.site_settings_footer, site),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
    )
}

/**
 * One of the flat wide tiles: a row's icon and text on a card of
 * its own, a touch taller than a row and well below the quick actions.
 */
@Composable
private fun RowScope.WideTile(tile: ZenTile) {
    Box(Modifier.weight(1f)) {
        Surface(
            onClick = tile.onClick,
            enabled = tile.enabled,
            shape = ZenListCardShape,
            color = zenTileColor(tile.checked == true),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { role = Role.Button }
                .zenTileSemantics(tile.checked),
        ) {
            WideTileLabel(
                tile.label,
                Modifier.graphicsLayer { alpha = if (tile.enabled) 1f else 0.38f },
                shrinks = tile.picture == null,
            ) {
                tile.Icon(MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        tile.anchored?.invoke()
    }
}

/** A wide tile's icon and name, the same in the menu and on its settings page. */
@Composable
internal fun WideTileLabel(
    title: String,
    modifier: Modifier = Modifier,
    /** An extension's name can be of any length: it keeps its size and is cut off instead. */
    shrinks: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val style = MaterialTheme.typography.bodyLarge
    Box(modifier.heightIn(min = DestinationTileHeight), contentAlignment = Alignment.CenterStart) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            icon()
            // Half the width: a large text size shrinks to fit instead of
            // cutting the name off.
            Text(
                text = title,
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize).takeIf { shrinks },
            )
        }
    }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    ZenListItem(
        headline = title,
        onClick = onClick,
        enabled = enabled,
        leadingContent = { Icon(imageVector = icon, contentDescription = null) },
        trailingContent = trailing,
    )
}

@Composable
private fun chevron(): @Composable () -> Unit = {
    Icon(
        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
    )
}

@Composable
private fun busy(): @Composable () -> Unit = {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun check(description: String? = null): @Composable () -> Unit = {
    Icon(Icons.Outlined.Check, contentDescription = description)
}

/** A row whose value opens a native dropdown with the alternatives. */
@Composable
private fun <T> ChoiceRow(
    icon: ImageVector,
    title: String,
    value: String,
    options: List<T>,
    optionTitle: @Composable (T) -> String,
    selected: T?,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MenuRow(
            icon = icon,
            title = title,
            enabled = enabled,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(value)
                    Icon(
                        imageVector = Icons.Outlined.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionTitle(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                    trailingIcon = if (option == selected) {
                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/**
 * The Save tile: bookmarks and the custom essentials. It only saves: its icon
 * never shows whether the page is saved already, and tapping it on a saved
 * page opens the sheet at the place the page is already in instead of
 * removing it. With both things to save to, a menu offers each.
 * Null when there is neither.
 */
@Composable
private fun rememberSaveTile(
    state: MiniBrowserViewModel.State,
    viewModel: MiniBrowserViewModel,
    canAddEssential: Boolean,
    isEssential: Boolean,
    essentialsFull: Boolean,
    onToggleEssential: () -> Unit,
): ZenTile? {
    val canBookmark = viewModel.canBookmark
    var menuOpen by remember { mutableStateOf(false) }
    if (!canBookmark && !canAddEssential) return null
    val hasPage = state.pageError == null &&
        (state.currentUrl.startsWith("http://") || state.currentUrl.startsWith("https://"))
    // The save sheet replaces the menu; the browser screen hosts it.
    val openSheet = { viewModel.beginBookmark() }
    val addTo = stringResource(R.string.bookmark_add_to)
    val essentialLabel = stringResource(
        if (isEssential) R.string.essentials_remove else R.string.essentials_add_page,
    )
    return ZenTile(
        icon = Icons.Outlined.BookmarkBorder,
        label = stringResource(R.string.browser_save_short),
        enabled = hasPage && !(canBookmark && !canAddEssential && state.bookmarkBusy),
        onClick = {
            when {
                canBookmark && canAddEssential -> menuOpen = true
                canBookmark -> openSheet()
                isEssential || !essentialsFull -> onToggleEssential()
            }
        },
        anchored = {
            ZenMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                positionProvider = rememberAnchoredMenuPositionProvider(),
            ) {
                ZenMenuGroup(index = 0, count = 1) {
                    ZenMenuItem(
                        text = { Text(addTo) },
                        onClick = {
                            menuOpen = false
                            openSheet()
                        },
                        index = 0,
                        count = 2,
                        leadingIcon = { Icon(Icons.Outlined.BookmarkBorder, contentDescription = null) },
                        enabled = !state.bookmarkBusy,
                    )
                    ZenMenuItem(
                        text = { Text(essentialLabel) },
                        onClick = {
                            menuOpen = false
                            onToggleEssential()
                        },
                        index = 1,
                        count = 2,
                        leadingIcon = {
                            Icon(
                                if (isEssential) Icons.Outlined.IndeterminateCheckBox else Icons.Outlined.AddBox,
                                contentDescription = null,
                            )
                        },
                        enabled = isEssential || !essentialsFull,
                    )
                }
            }
        },
    )
}

/** Minus, the readout that resets, plus: the site's own zoom. */
@Composable
private fun ZoomStepper(
    zoom: Float,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = onZoomOut, enabled = MiniBrowserZoom.canZoomOut(zoom)) {
            Icon(
                imageVector = Icons.Outlined.Remove,
                contentDescription = stringResource(R.string.browser_zoom_out),
            )
        }
        val resets = stringResource(R.string.browser_zoom_reset)
        TextButton(
            onClick = onReset,
            modifier = if (MiniBrowserZoom.canReset(zoom)) {
                Modifier.semantics { contentDescription = resets }
            } else {
                Modifier
            },
            enabled = MiniBrowserZoom.canReset(zoom),
        ) {
            Text(
                text = MiniBrowserZoom.percentLabel(zoom),
                style = MaterialTheme.typography.labelLarge,
                softWrap = false,
            )
        }
        IconButton(onClick = onZoomIn, enabled = MiniBrowserZoom.canZoomIn(zoom)) {
            Icon(
                imageVector = Icons.Outlined.Add,
                contentDescription = stringResource(R.string.browser_zoom_in),
            )
        }
    }
}

private fun choiceTitle(choice: SitePermissionChoice?): Int = when (choice) {
    SitePermissionChoice.ALLOW -> R.string.site_permission_allow
    SitePermissionChoice.BLOCK -> R.string.site_permission_block
    null -> R.string.site_permission_ask
}

private val SiteTranslationRule.title: Int
    get() = when (this) {
        SiteTranslationRule.DEFAULT -> R.string.browser_translate_site_default
        SiteTranslationRule.ALWAYS -> R.string.browser_translate_site_always
        SiteTranslationRule.NEVER -> R.string.browser_translate_site_never
    }

private val SitePermission.title: Int
    get() = when (this) {
        SitePermission.CAMERA -> R.string.site_permission_camera
        SitePermission.MICROPHONE -> R.string.site_permission_microphone
        SitePermission.LOCATION -> R.string.site_permission_location
        SitePermission.NOTIFICATIONS -> R.string.site_permission_notifications
    }

private val SitePermission.icon: ImageVector
    get() = when (this) {
        SitePermission.CAMERA -> Icons.Outlined.PhotoCamera
        SitePermission.MICROPHONE -> Icons.Outlined.Mic
        SitePermission.LOCATION -> Icons.Outlined.LocationOn
        SitePermission.NOTIFICATIONS -> Icons.Outlined.Notifications
    }
