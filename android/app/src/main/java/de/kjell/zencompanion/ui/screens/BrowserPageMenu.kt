package de.kjell.zencompanion.ui.screens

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.IndeterminateCheckBox
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.kjell.zencompanion.ui.sheets.title
import de.kjell.zencompanion.ui.sheets.ExtensionButtons
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.ZenListGroup
import de.kjell.zencompanion.ui.theme.LocalZenListRowSize
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenListRowSize
import de.kjell.zencompanion.ui.theme.ZenListSectionLabel
import de.kjell.zencompanion.ui.theme.ZenSwitchListItem
import de.kjell.zencompanion.ui.theme.ZenTile
import de.kjell.zencompanion.ui.theme.ZenTileRow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import de.kjell.zencompanion.ui.theme.ZenListCardShape
import de.kjell.zencompanion.ui.theme.zenListSegmentColor
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.ContentBlockingSettings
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
import de.kjell.zencompanion.ui.sheets.ZenSheet
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import de.kjell.zencompanion.ui.theme.rememberAnchoredMenuPositionProvider
import de.kjell.zencompanion.ui.theme.ZenLayout

/** How long Site Settings takes to push in or out, and the sheet to follow. */
private const val MenuPushMs = 280

private val MenuGroupGap = 10.dp

/**
 * The menu's rows, tighter than a settings page's so the sheet leaves more of
 * the page in view, but with a little air over the 48 dp touch target.
 */
private val MenuRowHeight = 50.dp
private val MenuRowSize = ZenListRowSize(minHeight = MenuRowHeight, verticalPadding = 9.dp)

/** Downloads and Extensions, on top of the menu. */
private val DestinationTileHeight = 52.dp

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
    canSendToDevice: Boolean,
    onSendToDevice: () -> Unit,
    canPin: Boolean,
    /** Signed in with spaces: the Pin tile is there (enabled by [canPin]). */
    pinAvailable: Boolean = false,
    onFind: () -> Unit,
    onShare: () -> Unit,
    onOpenDownloads: () -> Unit,
    /** Null while no extension could do anything here: none is on, or the page is private. */
    onManageExtensions: (() -> Unit)?,
    onPin: () -> Unit,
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
        MenuPage.EXTENSIONS -> if (onManageExtensions != null) MenuPage.EXTENSIONS else MenuPage.MAIN
        else -> state.menuPage
    }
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
                    if (shown == MenuPage.SITE_SETTINGS) {
                        val blockedCount by viewModel.blockedCount.collectAsState()
                        SiteSettingsPage(
                            state = state,
                            viewModel = viewModel,
                            host = host,
                            blockedCount = blockedCount,
                            settings = blockingSettings,
                            onAdsTrackersChange = onAdsTrackersChange,
                            onCookieBannersChange = onCookieBannersChange,
                            permissions = permissions,
                            translationRules = translationRules,
                            showsTranslation = canTranslatePage,
                            onTranslationRuleChange = onTranslationRuleChange,
                            onBack = onBackToMenu,
                        )
                    } else if (shown == MenuPage.EXTENSIONS) {
                        ExtensionsPage(
                            onDismiss = onDismiss,
                            onManage = { onManageExtensions?.invoke() },
                            onBack = onBackToMenu,
                        )
                    } else {
                        MainPage(
                            state = state,
                            viewModel = viewModel,
                            signedIn = signedIn,
                            canSendToDevice = canSendToDevice,
                            onSendToDevice = onSendToDevice,
                            canPin = canPin,
                            pinAvailable = pinAvailable,
                            onFind = onFind,
                            onShare = onShare,
                            onOpenDownloads = onOpenDownloads,
                            showsExtensions = onManageExtensions != null,
                            onOpenPage = onOpenPage,
                            onPin = onPin,
                            canAddEssential = canAddEssential,
                            isEssential = isEssential,
                            essentialsFull = essentialsFull,
                            onToggleEssential = onToggleEssential,
                            translation = translation,
                            canTranslatePage = canTranslatePage,
                            onTranslateRow = onTranslateRow,
                            onDismiss = onDismiss,
                            splitActive = splitActive,
                            keepOpen = keepOpen,
                            onToggleKeepOpen = onToggleKeepOpen,
                            onSplitView = onSplitView,
                            onSwapSplit = onSwapSplit,
                            onSeparateSplit = onSeparateSplit,
                        )
                    }
                }
            } }
            if (addressRow != null) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) { addressRow() }
            }
        }
    }
}

@Composable
private fun MainPage(
    state: MiniBrowserViewModel.State,
    viewModel: MiniBrowserViewModel,
    signedIn: Boolean,
    canSendToDevice: Boolean,
    onSendToDevice: () -> Unit,
    canPin: Boolean,
    /** Signed in with spaces: the Pin tile is there (enabled by [canPin]). */
    pinAvailable: Boolean = false,
    onFind: () -> Unit,
    onShare: () -> Unit,
    onOpenDownloads: () -> Unit,
    showsExtensions: Boolean,
    onOpenPage: (MenuPage) -> Unit,
    onPin: () -> Unit,
    /** "Add to Essentials": the row is on and shows the custom set. */
    canAddEssential: Boolean = false,
    isEssential: Boolean = false,
    essentialsFull: Boolean = false,
    onToggleEssential: () -> Unit = {},
    translation: PageTranslationState,
    canTranslatePage: Boolean,
    onTranslateRow: () -> Unit,
    onDismiss: () -> Unit,
    splitActive: Boolean,
    keepOpen: Boolean?,
    onToggleKeepOpen: () -> Unit,
    onSplitView: () -> Unit,
    onSwapSplit: () -> Unit,
    onSeparateSplit: () -> Unit,
) {
    // Opening the menu re-reads the active source: the setting, or the Zen
    // tree, may have changed since the page loaded.
    LaunchedEffect(Unit) { viewModel.refreshBookmarkState() }
    Column(verticalArrangement = Arrangement.spacedBy(MenuGroupGap)) {
        // Downloads and Extensions belong to the app, not to the page: two flat
        // tiles, their icons in line with the rows below.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DestinationTile(
                icon = Icons.Outlined.Download,
                title = stringResource(R.string.downloads_title),
                onClick = {
                    onDismiss()
                    onOpenDownloads()
                },
            )
            if (showsExtensions) {
                DestinationTile(
                    icon = Icons.Outlined.Extension,
                    title = stringResource(R.string.extensions_title),
                    onClick = { onOpenPage(MenuPage.EXTENSIONS) },
                )
            }
        }

        // The page's settings and tools. Copy Link is in the bar, beside the
        // reload.
        ZenListGroup {
            val summary = MiniBrowserZoom.displaySummary(state.pageZoom, state.requestsDesktopSite)
            MenuRow(
                icon = Icons.Outlined.Tune,
                title = stringResource(R.string.browser_site_settings),
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (summary != null) Text(summary, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        chevron()()
                    }
                },
                onClick = { onOpenPage(MenuPage.SITE_SETTINGS) },
            )
            if (canTranslatePage) {
                val translateTrailing: (@Composable () -> Unit)? = when {
                    translation.isBusy -> { { Busy() } }
                    translation is PageTranslationState.Translated -> {
                        { Icon(Icons.Outlined.Check, contentDescription = null) }
                    }
                    else -> null
                }
                MenuRow(
                    icon = Icons.Outlined.Translate,
                    title = stringResource(
                        when {
                            translation is PageTranslationState.Translated -> R.string.browser_translate_original
                            translation.isBusy -> R.string.browser_translate_cancel
                            else -> R.string.browser_translate_page
                        },
                    ),
                    trailing = translateTrailing,
                    onClick = onTranslateRow,
                )
            }
            val readerTrailing: (@Composable () -> Unit)? = when {
                state.readerLoading -> { { Busy() } }
                state.readerArticle != null -> { { Icon(Icons.Outlined.Check, contentDescription = null) } }
                else -> null
            }
            MenuRow(
                icon = Icons.Outlined.Description,
                title = stringResource(R.string.browser_reader),
                trailing = readerTrailing,
                // Same as iOS: off while the article is being read or no page shows.
                enabled = !state.readerLoading && state.currentUrl.isNotEmpty(),
                onClick = viewModel::toggleReader,
            )
        }

        // What concerns the tab, in a card of its own, apart from the page's
        // tools: Send to Device, Keep tab open and the split actions. The link
        // sheet's page is no tab yet: it can only be sent.
        val isTab = LocalLinkSheet.current == null
        if (canSendToDevice || isTab) ZenListGroup {
            if (canSendToDevice) {
                MenuRow(
                    icon = Icons.Outlined.Devices,
                    title = stringResource(R.string.send_tab_title),
                    trailing = chevron(),
                    onClick = onSendToDevice,
                )
            }
            if (isTab && keepOpen != null) {
                val check: (@Composable () -> Unit)? =
                    if (keepOpen) { { Icon(Icons.Outlined.Check, contentDescription = stringResource(R.string.kept_kept_open)) } } else null
                MenuRow(
                    icon = Icons.Outlined.Anchor,
                    title = stringResource(R.string.kept_keep_open),
                    trailing = check,
                    onClick = {
                        onDismiss()
                        onToggleKeepOpen()
                    },
                )
            }
            if (!isTab) return@ZenListGroup
            if (splitActive) {
                MenuRow(
                    icon = Icons.Outlined.SwapHoriz,
                    title = SplitViewText.swap,
                    onClick = {
                        onDismiss()
                        onSwapSplit()
                    },
                )
                MenuRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_split_view_separate),
                    title = SplitViewText.separateTabs,
                    onClick = {
                        onDismiss()
                        onSeparateSplit()
                    },
                )
            } else {
                MenuRow(
                    icon = ImageVector.vectorResource(R.drawable.ic_split_view),
                    title = SplitViewText.splitView,
                    enabled = state.currentUrl.isNotEmpty() && state.pageError == null,
                    onClick = {
                        onDismiss()
                        onSplitView()
                    },
                )
            }
        }

        // The quick actions: one connected row of equal tiles. Left to right:
        // Find, Share, Save, Pin.
        val saveTile = rememberSaveTile(
            state = state,
            viewModel = viewModel,
            canAddEssential = canAddEssential,
            isEssential = isEssential,
            essentialsFull = essentialsFull,
            onToggleEssential = onToggleEssential,
        )
        val tiles = buildList {
            add(ZenTile(Icons.Outlined.Search, stringResource(R.string.browser_find_short), onFind))
            add(ZenTile(Icons.Outlined.Share, stringResource(R.string.browser_share), onShare))
            saveTile?.let(::add)
            if (pinAvailable) {
                val effectiveKind = if (viewModel.allowsNormalTabs) state.saveKind else SaveKind.PINNED
                add(
                    ZenTile(
                        icon = Icons.Outlined.PushPin,
                        label = stringResource(
                            if (effectiveKind == SaveKind.NORMAL) R.string.browser_save_short else R.string.browser_pin_short,
                        ),
                        onClick = onPin,
                        enabled = canPin,
                    ),
                )
            }
        }
        ZenTileRow(tiles)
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

/**
 * How the page is shown, and below it the site's own switches. A page without
 * a web host, such as an extension's options, has only the first.
 */
@Composable
private fun SiteSettingsPage(
    state: MiniBrowserViewModel.State,
    viewModel: MiniBrowserViewModel,
    host: String?,
    blockedCount: Int,
    settings: ContentBlockingSettings,
    onAdsTrackersChange: (Boolean) -> Unit,
    onCookieBannersChange: (Boolean) -> Unit,
    permissions: SitePermissionStore,
    translationRules: SiteTranslationRules,
    showsTranslation: Boolean,
    onTranslationRuleChange: (SiteTranslationRule) -> Unit,
    onBack: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MenuGroupGap)) {
        MenuPageHeader(stringResource(R.string.browser_site_settings), host?.let(::blockingSiteKey), onBack)

        // How this page is shown, first: per tab and session-only, unlike the
        // site's own settings below. The sheet stays open while the zoom moves,
        // so each step shows on the page above.
        ZenListGroup {
            CompositionLocalProvider(LocalZenListRowSize provides ZoomRowSize) {
                ZenListItem(
                    headline = stringResource(R.string.browser_page_zoom),
                    leadingContent = { Icon(Icons.Outlined.FormatSize, contentDescription = null) },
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
            ZenSwitchListItem(
                headline = stringResource(R.string.browser_desktop_site),
                checked = state.requestsDesktopSite,
                onCheckedChange = { viewModel.toggleDesktopSite() },
                icon = Icons.Outlined.DesktopWindows,
            )
        }

        if (host != null) {
            SiteControls(
                host = host,
                blockedCount = blockedCount,
                settings = settings,
                onAdsTrackersChange = onAdsTrackersChange,
                onCookieBannersChange = onCookieBannersChange,
                permissions = permissions,
                translationRules = translationRules,
                showsTranslation = showsTranslation,
                onTranslationRuleChange = onTranslationRuleChange,
            )
        }
    }
}

/** What is set for this site: blocking, translation, permissions and its certificate. */
@Composable
private fun SiteControls(
    host: String,
    blockedCount: Int,
    settings: ContentBlockingSettings,
    onAdsTrackersChange: (Boolean) -> Unit,
    onCookieBannersChange: (Boolean) -> Unit,
    permissions: SitePermissionStore,
    translationRules: SiteTranslationRules,
    showsTranslation: Boolean,
    onTranslationRuleChange: (SiteTranslationRule) -> Unit,
) {
    val site = blockingSiteKey(host)
    // The pair's one switch: usable when Settings leaves either category on.
    // Checked when any category that is on in Settings is still on for this
    // site, so a site that turned off only the ads it can turn off reads Off.
    val blockingEnabled = AdsAndTrackers.any { settings.isOn(it) }
    val blockingOn = AdsAndTrackers.any { category ->
        settings.isOn(category) && settings.isOn(category, host)
    }
    val cookieBannersOn = settings.isOn(BlockCategory.COOKIE_BANNERS, host)
    val cookieBannersEnabled = settings.isOn(BlockCategory.COOKIE_BANNERS)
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

    ZenListGroup {
        ZenSwitchListItem(
            headline = stringResource(R.string.site_settings_block_ads_trackers),
            checked = blockingOn,
            onCheckedChange = onAdsTrackersChange,
            enabled = blockingEnabled,
            icon = Icons.Outlined.Shield,
            supportingText = when {
                !blockingEnabled -> stringResource(R.string.blocking_off_in_settings)
                blockedCount > 0 -> stringResource(R.string.site_settings_blocked, blockedCount)
                else -> null
            },
        )
        ChoiceRow(
            icon = Icons.Outlined.Cookie,
            title = stringResource(R.string.browser_cookie_banners),
            value = stringResource(
                when {
                    !cookieBannersEnabled -> R.string.blocking_off_in_settings
                    cookieBannersOn -> settings.cookieBannerMode.title
                    else -> R.string.browser_cookie_mode_off
                },
            ),
            enabled = cookieBannersEnabled,
            options = listOf(true, false),
            optionTitle = {
                stringResource(
                    if (it) settings.cookieBannerMode.title else R.string.browser_cookie_mode_off,
                )
            },
            selected = cookieBannersOn,
            onSelect = onCookieBannersChange,
        )
    }

    // This Site: the page's own translation rule, kept out of the menu.
    if (showsTranslation) {
        Column {
            ZenListSectionLabel(stringResource(R.string.site_settings_this_site))
            ZenListGroup {
                var rule by remember(host) { mutableStateOf(translationRules.rule(host)) }
                ChoiceRow(
                    icon = Icons.Outlined.Translate,
                    title = stringResource(R.string.browser_translate_site),
                    value = stringResource(rule.title),
                    options = SiteTranslationRule.entries,
                    optionTitle = { stringResource(it.title) },
                    selected = rule,
                    onSelect = { option ->
                        rule = option
                        translationRules.set(host, option)
                        onTranslationRuleChange(option)
                    },
                )
            }
        }
    }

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
 * One of the flat tiles on top of the menu: a row's icon and text on a card of
 * its own, a touch taller than a row and well below the quick actions.
 */
@Composable
private fun RowScope.DestinationTile(icon: ImageVector, title: String, onClick: () -> Unit) {
    val style = MaterialTheme.typography.bodyLarge
    Surface(
        onClick = onClick,
        shape = ZenListCardShape,
        color = zenListSegmentColor(),
        modifier = Modifier
            .weight(1f)
            .heightIn(min = DestinationTileHeight)
            .semantics { role = Role.Button },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Half the width: a large text size shrinks to fit instead of
            // cutting the name off.
            Text(
                text = title,
                style = style,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize),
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
private fun Busy() {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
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
        TextButton(
            onClick = onReset,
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
