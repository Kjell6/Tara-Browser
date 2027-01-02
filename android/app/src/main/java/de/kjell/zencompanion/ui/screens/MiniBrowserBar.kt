package de.kjell.zencompanion.ui.screens

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import android.content.ClipData
import androidx.compose.runtime.rememberCoroutineScope
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.browser.ImageSearchSource
import de.kjell.zencompanion.ui.browser.ImageSearchPictures
import de.kjell.zencompanion.util.Haptics
import java.text.BreakIterator
import android.content.ClipboardManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.lerp
import de.kjell.zencompanion.ui.browser.BarGlowLook
import de.kjell.zencompanion.ui.browser.LocalLinkSheet
import de.kjell.zencompanion.ui.components.EyesIcons
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import de.kjell.zencompanion.ui.theme.ZenLayout
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.material.icons.outlined.Check
import androidx.compose.animation.togetherWith
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.ArrowOutward
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import de.kjell.zencompanion.ui.theme.zenListSegmentColor
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import de.kjell.zencompanion.ui.browser.submitOnEnter
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.Spring
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.abs
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.coerceIn
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.round
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.BrowserVisit
import de.kjell.zencompanion.data.SitePermissionStore
import de.kjell.zencompanion.data.SitePermissions
import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.data.SiteTranslationRules
import de.kjell.zencompanion.data.SiteTranslationRulesStore
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.ContentBlockingSettings
import de.kjell.zencompanion.ui.browser.AddressSuggestion
import de.kjell.zencompanion.data.SearchEssential
import de.kjell.zencompanion.ui.components.SearchEssentialsGrid
import de.kjell.zencompanion.ui.browser.MiniBrowserViewModel
import de.kjell.zencompanion.ui.browser.PageHistoryEntry
import de.kjell.zencompanion.ui.components.Favicon
import de.kjell.zencompanion.ui.browser.translation.PageTranslationState
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.sheets.icon
import de.kjell.zencompanion.ui.sheets.title
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.chrome
import de.kjell.zencompanion.ui.browser.LocalBarGlow
import de.kjell.zencompanion.ui.browser.barPane
import de.kjell.zencompanion.ui.theme.ZenListItem
import de.kjell.zencompanion.ui.theme.ZenSwipeToDelete
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateDpAsState
import de.kjell.zencompanion.ui.theme.rowPressFeedback
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration

/**
 * The bar sits on the page's own color, nudged away from it so the plate is
 * visible: a touch darker on light colors, a touch lighter on dark ones.
 */
internal fun Color.nudgedForBar(amount: Float = 0.08f): Color {
    val target = if (luminance() < 0.5f) 1f else 0f
    return Color(
        red = red + (target - red) * amount,
        green = green + (target - green) * amount,
        blue = blue + (target - blue) * amount,
        alpha = alpha,
    )
}

// MARK: - Metrics

/** The chrome's shapes. Its surfaces are glass: the page's own pixels, blurred
 *  and tinted, under a dome and a gradient rim (see `GlassSurface.kt`). */
private val DockShape = CircleShape

/** The page's rows: slimmer than iOS's 44 and M3's 48dp touch target. Compose
 *  still answers a finger within 48dp of a smaller button, so only the look
 *  shrinks and the bar takes less of the page. */
private val BarHeight = 38.dp
private val PageDockSide = 40.dp
/** The search field keeps M3's full 48: it is typed into, not glanced at. */
private val ComposerHeight = 48.dp

/** The way back and the clear button inside the composer. */
private val ComposerButtonSize = 32.dp

/** Under those buttons: centres them on a one-line composer. */
private val ComposerButtonInset = (ComposerHeight - ComposerButtonSize) / 2

/** A long address wraps instead of scrolling sideways, up to this many lines;
 *  past them the field scrolls inside itself. */
private const val ComposerMaxLines = 5
/** The field's ends stay round as it grows: one line still looks like the pill. */
private val ComposerShape = RoundedCornerShape(ComposerHeight / 2)
/** Air above and below the text once it runs to more than one line. */
private val ComposerTextPadding = 12.dp
/** Glyphs in the page's slimmer rows: smaller than M3's 24, so they keep the
 *  air around them that the full-size buttons give theirs. */
private val PageDockIcon = 20.dp
/**
 * The overview's dock stands in for the page's while one morphs into the
 * other: the page's own dock keeps out of sight meanwhile.
 */
internal val LocalDockStandIn = compositionLocalOf { false }

/** The dock's wide plus: a touch lower than the round buttons beside it, so
 *  its broad shape does not read heavier than the address bar above. */
private val PagePlusHeight = 34.dp
private val PagePlusWidth = 76.dp
private val NavIcon = 22.dp
/** The overview's buttons keep the full 48, as iOS's overview dock does. */
internal val DockSide = 48.dp
private val CloseWidth = 88.dp
private val CloseHeight = 48.dp
/** The overview's plus: the same 100×46 as iOS. */
private val OverviewPlusWidth = 96.dp
private val OverviewPlusHeight = 48.dp
private val RowGap = 8.dp
/** Between the address row and the dock: a little tighter than [RowGap]. */
private val BetweenRows = 5.dp

/** The bar turning into the composer, and the dock fading as it does. */
internal const val BarMorphMs = 160
/** How far the dock drops into the gesture area: the safe area is not touched,
 * only the slack above it is used up. */
private val BottomLift = 15.dp
/** Least air between the dock and the screen edge: enough to clear the gesture
 *  area, not so much that the bar floats. */
private val MinBottomGap = 16.dp

/** Air below the dock for a given navigation-bar inset. */
internal fun barBottomGap(navigationInset: Dp): Dp =
    (navigationInset - BottomLift).coerceAtLeast(MinBottomGap)

/**
 * The navigation-bar inset the dock is laid out against. The dock drops into
 * the gesture area ([BottomLift]), which only holds a handle. A tablet's
 * persistent taskbar or three-button navigation are tappable, so there the
 * dock stays clear of them: the inset grows by the lift it would take away,
 * plus a row gap of air.
 */
@Composable
internal fun dockNavigationInset(): Dp {
    val navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val tappable = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()
    return if (tappable > 0.dp) navigation + BottomLift + RowGap else navigation
}
/** Air above the first row, so the bar background does not end flush with it.
 *  Small on purpose: the band belongs to the page's last line, not to the bar. */
private val TopGap = 6.dp
/** Pulls the outer dock buttons inwards, like the iOS chrome. */
private val DockInset = 7.dp

/**
 * Bottom browser chrome (port of iOS `MiniBrowserChrome`), bottom to top:
 *
 *   [pages] [+] [x]   the open pages, a new page, the way out
 *   [history] [+] [spaces]  the same row over the overview, with them
 *   [navigation bar]  back, forward, the domain, menu, reload
 *   [menu panel]      only while the menu is open: it grows above the bar
 *
 * Unlike iOS's system material, the glass is made here: the page behind the
 * chrome is captured and blurred, then tinted. The bar is wrapped in
 * `ZenTheme(darkTheme = isDark)` by the screen, so every color here follows the
 * chrome's scheme rather than the system theme.
 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun MiniBrowserBar(
    state: MiniBrowserViewModel.State,
    viewModel: MiniBrowserViewModel,
    /** Signed out there is no pin control and no save confirmation. */
    signedIn: Boolean,
    onClose: () -> Unit,
    /** The spaces lie behind the browser: the middle of the dock opens a new page. */
    leavesToSpaces: Boolean = false,
    /**
     * Minimal controls: the upper row is gone with a page on screen, and its
     * controls move into the menu; only the dock stays.
     */
    hidesTopBar: Boolean = false,
    /**
     * Compact controls: the dock's middle is the page's address instead of the
     * new-page button, and scrolled away the row folds into the pill.
     */
    compactBar: Boolean = false,
    /**
     * Runs before the page menu opens: a locked private page opens it only
     * once the system prompt has opened the page.
     */
    beforeMenu: (open: () -> Unit) -> Unit = { it() },
    /** Open pages on this phone; the dock's button shows the count. */
    pageCount: Int,
    onOpenPages: () -> Unit,
    /** A new page from the dock; with the spaces behind the browser only. */
    onNewPage: () -> Unit = {},
    /** The page has no history left, but a link opened it: Back returns there. */
    canReturnToOpener: Boolean,
    onReturnToOpener: () -> Unit,
    /** What a long press on Back and on Forward offers; null on a locked page. */
    backHistory: NavHistory? = null,
    forwardHistory: NavHistory? = null,
    swipe: PageSwipe,
    effectiveUrl: String,
    addressText: TextFieldValue,
    onAddressTextChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    /** The composer is on the keyboard, on its way up or down. */
    ridesKeyboard: Boolean,
    onAddressFocusedChange: (Boolean) -> Unit,
    onBeginAddressEdit: () -> Unit,
    onCancelAddressEdit: () -> Unit,
    onSubmitAddress: (String) -> Unit,
    /**
     * Whether the new page opens private; null where that is no choice (the
     * page has an address).
     */
    isPrivate: Boolean? = null,
    onTogglePrivate: () -> Unit = {},
    /** Searches with a picture; null while image search is not offered. */
    onImageSearch: ((ImageSearchSource) -> Unit)? = null,
    /**
     * Scrolled away in standard mode: the dock folds down and the address bar
     * shrinks into a small pill with the domain, low on the screen. A tap on
     * the pill calls [onExpand].
     */
    minimized: Boolean = false,
    onExpand: () -> Unit = {},
    /**
     * A split's active bar: one row (pages, address pill, menu) that folds into
     * the 24 dp split pill when [minimized]. Hidden while a picker has no bar.
     */
    splitBar: Boolean = false,
    splitBarAtTop: Boolean = false,
    /** The page in front is a locked private one: no address in the dock's middle. */
    locked: Boolean = false,
    /** A drag that starts on a split's pill moves the handle (upper half only). */
    onPillDrag: ((SplitPillDrag) -> Unit)? = null,
    /** The active tab is a split: the menu card offers Swap/Separate Tabs. */
    splitActive: Boolean = false,
    /** Whether the tab is kept open; null hides the row. */
    keepOpen: Boolean? = null,
    onToggleKeepOpen: () -> Unit = {},
    onSplitView: () -> Unit = {},
    onSwapSplit: () -> Unit = {},
    onSeparateSplit: () -> Unit = {},
    /** A new page still being built: its search sheet waits below the screen. */
    searchHeld: Boolean = false,
    /** The page's answers: a private page's never reach the phone's. */
    permissions: SitePermissionStore = SitePermissions,
    /** The page's translation rules: a private page's never reach the phone's. */
    translationRules: SiteTranslationRules = SiteTranslationRulesStore,
    /** False while a page error covers the page: there is nothing to pin. */
    canPin: Boolean = true,
    /** Signed in with spaces: the menu has a Pin tile. */
    pinAvailable: Boolean = false,
    onPickSuggestion: (String) -> Unit,
    onPickVisit: (BrowserVisit) -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onStop: () -> Unit,
    /** Long press Reload: bypass the cache for this one load. */
    onHardReload: () -> Unit,
    /** Long press Reload: show the page once with blocking off. */
    onReloadWithoutBlocking: () -> Unit,
    onCopyLink: CopyLinkAction,
    onFind: () -> Unit,
    onShare: () -> Unit,
    /** Null where the page cannot go to another device. */
    onSendToDevice: (() -> Unit)?,
    /** The browser's downloads list. */
    onOpenDownloads: () -> Unit,
    menuExtras: PageMenuExtras,
    onManageExtensions: (() -> Unit)?,
    onPin: (SaveKind) -> Unit,
    /** The site's own switches, on the menu's second page. */
    blockingSettings: ContentBlockingSettings,
    blockingHost: String?,
    onSiteBlockingChange: (BlockCategory, Boolean) -> Unit,
    /** One site switch for both ad and tracker overrides. */
    onAdsTrackersChange: (Boolean) -> Unit,
    /** The page's translation, as the menu shows it. */
    translation: PageTranslationState,
    /** False when this page view can't talk to the page script at all. */
    canTranslatePage: Boolean,
    onTranslateRow: () -> Unit,
    /** The site's new translation rule, for the page that is open. */
    onTranslationRuleChange: (SiteTranslationRule) -> Unit = {},
    /** The page's own color, nudged: the profile for the bar's picture of it. */
    barColor: Color,
    /**
     * The essentials row of the search layer, already resolved from its
     * source. Empty when the row is off or the source has none.
     */
    essentials: List<SearchEssential> = emptyList(),
    /** A tapped essential opens like a typed address. */
    onOpenEssential: (String) -> Unit = {},
    /** Long press on a custom tile in the search layer. */
    onRemoveEssential: (SearchEssential) -> Unit = {},
    /** The page menu offers "Add to Essentials" for this page. */
    canAddEssential: Boolean = false,
    /** The page is one of the custom essentials already. */
    isEssential: Boolean = false,
    /** The custom set is full: nothing more can be added. */
    essentialsFull: Boolean = false,
    onToggleEssential: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Where the controls begin in the window: the page is read above it. */
    onControlsTop: (Float) -> Unit = {},
) {
    val zen = LocalZenColors.current
    // The essentials take the place of the suggestions while nothing has been
    // typed: the field is empty, or still holds the page's own address. The
    // first keystroke hands the space to the suggestions.
    val addressUntyped = addressText.text.trim().let { it.isEmpty() || it == state.addressAtFocus }
    val showsEssentials = state.isAddressFocused && essentials.isNotEmpty() && addressUntyped
    // The temporary bypass only exists where blocking actually runs for the
    // site: with both switches off for it, there is nothing to show original.
    val canReloadWithoutBlocking = state.pageError == null &&
        // Nothing is loaded on an empty page, and a failed load has no page to
        // show unblocked: the action has nothing to act on in either.
        state.currentUrl.isNotEmpty() &&
        blockingHost != null &&
        (blockingSettings.isOn(BlockCategory.ADS, blockingHost) ||
            blockingSettings.isOn(BlockCategory.TRACKERS, blockingHost))

    val motion = MaterialTheme.motionScheme
    val reducedMotion = rememberReducedMotion()
    // 0 with the full bar, 1 with the pill. One spring drives the pill's
    // size, the label's scale, the glyphs' fade and the dock folding away, so
    // they move as one piece and a tap halfway turns it around smoothly.
    val miniProgress = remember { Animatable(if (minimized) 1f else 0f) }
    val miniSpec = if (rememberReducedMotion()) snap() else motion.defaultSpatialSpec<Float>()
    // A page chosen in the overview comes with its full bar while the overview's
    // dock stands in for this one: a pill still growing would lie under it.
    val dockStandIn = LocalDockStandIn.current
    LaunchedEffect(minimized) {
        val target = if (minimized) 1f else 0f
        if (dockStandIn) miniProgress.snapTo(target) else miniProgress.animateTo(target, miniSpec)
    }
    // Read ahead of the effect above, which only runs after the first frame.
    val fullAtOnce = dockStandIn && !minimized
    val mini = { if (fullAtOnce) 0f else miniProgress.value }
    val dockGone by remember(fullAtOnce) { derivedStateOf { mini() >= 0.999f } }
    val barFull by remember(fullAtOnce) { derivedStateOf { mini() <= 0.001f } }
    // The suggestions and the bar sit on one sheet that is up for as long as
    // the address is edited: it runs from edge to edge and on under the
    // keyboard, so the keys sit in it like in a system sheet instead of the
    // list floating above them. Without suggestions it folds down to just
    // behind the bar, and opens its top corners as the list arrives.
    val sheetCorner by animateDpAsState(
        targetValue = if (state.suggestionRows.isEmpty() && !showsEssentials) {
            SuggestionSheetCornerFolded
        } else {
            SuggestionSheetCornerOpen
        },
        animationSpec = tween(if (rememberReducedMotion()) 0 else SuggestionMs),
        label = "addressSheetCorner",
    )
    // The address panel: its own raised surface, a clear step up from the
    // dark backdrop the page recedes into, in either mode.
    val sheetColor = if (zen.isDark) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    // A blank page has no address to morph from: its search sheet slides up
    // from below the screen with the field on it, like a system sheet, while
    // the dock fades where it stands. 0 is below the screen, 1 in place.
    val blank = effectiveUrl.isEmpty()
    val rise = remember { Animatable(if (state.isAddressFocused && blank) 0f else 1f) }
    val riseSpec = if (rememberReducedMotion()) snap() else spring<Float>(dampingRatio = 0.9f, stiffness = 260f)
    // The focus the rise last saw: a field that just opened starts below.
    var riseSawFocus by remember { mutableStateOf(state.isAddressFocused) }
    LaunchedEffect(state.isAddressFocused, searchHeld, blank) {
        val opening = state.isAddressFocused && !riseSawFocus
        riseSawFocus = state.isAddressFocused
        when {
            !state.isAddressFocused || !blank -> rise.snapTo(1f)
            searchHeld -> rise.snapTo(0f)
            else -> {
                if (opening) rise.snapTo(0f)
                rise.animateTo(1f, riseSpec)
            }
        }
    }
    val rising = state.isAddressFocused && blank
    // Read while drawing: the frame the field opens is already below, before
    // the effect above has run.
    val riseNow = {
        if (rising && (searchHeld || !riseSawFocus)) 0f else rise.value
    }
    var columnHeight by remember { mutableIntStateOf(0) }
    val sheetInset = with(LocalDensity.current) { SuggestionSheetTopInset.toPx() }
    val riseOffset = { (1f - riseNow()) * (columnHeight + sheetInset) }
    val barGlow = LocalBarGlow.current
    // Under the open menu the bar takes on the sheet: its ground the sheet's
    // colour without the rim, its buttons the white of the sheet's rows. While
    // the address is edited the ground steps aside instead: the address panel
    // is its own rounded surface over the backdrop.
    if (barGlow != null) {
        val menuGround = zen.grouped
        val menuPane = zenListSegmentColor()
        SideEffect {
            barGlow.menuGround = menuGround
            barGlow.menuPane = menuPane
        }
        val reduced = rememberReducedMotion()
        LaunchedEffect(barGlow, state.menuExpanded) {
            Animatable(barGlow.menu).animateTo(
                targetValue = if (state.menuExpanded) 1f else 0f,
                animationSpec = tween(if (reduced) 0 else MenuCoverMs),
            ) { barGlow.menu = value }
        }
        // In the new page's very first frame already: an effect that launches
        // comes a frame late, and the ground would flash up.
        if (searchHeld) SideEffect { barGlow.away = 1f }
        LaunchedEffect(barGlow, state.isAddressFocused, rising, searchHeld) {
            // A rising sheet slides over the bar's ground, which stays until
            // it is covered: only the buttons on it fade. A page still flying
            // in from the deck has no ground to show at all.
            if (rising && !searchHeld) {
                snapshotFlow { riseNow() }.first { it >= 0.999f }
                barGlow.away = 1f
                return@LaunchedEffect
            }
            Animatable(barGlow.away).animateTo(
                targetValue = if (state.isAddressFocused) 1f else 0f,
                animationSpec = tween(if (reduced || searchHeld) 0 else BarMorphMs),
            ) { barGlow.away = value }
        }
    }
    // In minimal mode the upper row's loading fill has no bar to live in: the
    // same fill runs as a thin line along the top edge of the dock instead.
    val dockFillWidth = remember { Animatable(0f) }
    val dockFillAlpha = remember { Animatable(0f) }
    val currentProgress by viewModel.progress.collectAsState()
    LaunchedEffect(hidesTopBar, state.isLoading) {
        if (!hidesTopBar) return@LaunchedEffect
        if (state.isLoading) {
            dockFillWidth.snapTo(0f)
            dockFillAlpha.snapTo(1f)
            snapshotFlow { currentProgress }.collectLatest { next ->
                if (next > dockFillWidth.value) dockFillWidth.animateTo(next, tween(250))
            }
        } else if (dockFillAlpha.value > 0f) {
            dockFillWidth.animateTo(1f, tween(280))
            dockFillAlpha.animateTo(0f, tween(300))
            dockFillWidth.snapTo(0f)
        }
    }
    // The sheet comes and goes with the composer rather than popping in
    // under it.
    val sheetAlpha by animateFloatAsState(
        targetValue = if (state.isAddressFocused) 1f else 0f,
        animationSpec = tween(if (rememberReducedMotion()) 0 else BarMorphMs),
        label = "addressSheetAlpha",
    )
    val menuShown = remember { MutableTransitionState(false) }
    menuShown.targetState = state.menuExpanded
    val bottomSheet = splitBarAtTop && (menuShown.currentState || menuShown.targetState || !menuShown.isIdle)
    // On a tablet or an unfolded foldable the controls keep to a centred
    // column; the bar's background strip still runs from edge to edge.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (bottomSheet) Modifier.fillMaxHeight() else Modifier)
            .onSizeChanged { columnHeight = it.height }
            .drawBehind {
                // Rising, the sheet is whole from the start: the motion is
                // what brings it, not a fade.
                val alpha = if (rising) 1f else sheetAlpha
                if (alpha <= 0f) return@drawBehind
                val top = -SuggestionSheetTopInset.toPx() + riseOffset()
                // Down past the bar and off the screen: the sheet never shows
                // a bottom edge.
                drawRoundRect(
                    color = sheetColor.copy(alpha = sheetColor.alpha * alpha),
                    topLeft = Offset(0f, top),
                    size = Size(
                        width = size.width,
                        height = size.height - top + SuggestionSheetRunout.toPx(),
                    ),
                    cornerRadius = CornerRadius(sheetCorner.toPx()),
                )
            },
        verticalArrangement = when {
            bottomSheet -> TopSplitMenuArrangement
            splitBarAtTop -> TopSplitArrangement
            else -> Arrangement.Top
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Swapping and separating move the bar to another place, and a menu still
        // sliding away would jump along with it: they wait until it is gone.
        val menuScope = rememberCoroutineScope()
        val swapNow by rememberUpdatedState(onSwapSplit)
        val separateNow by rememberUpdatedState(onSeparateSplit)
        fun onceMenuIsGone(action: () -> Unit) {
            menuScope.launch {
                snapshotFlow { menuShown.isIdle && !menuShown.currentState }.first { it }
                action()
            }
        }
        AnimatedVisibility(
            visibleState = menuShown,
            modifier = Modifier.weight(1f, fill = false).clipToBounds(),
            // No overshoot: a bounce would lift the sheet off the bar for a
            // moment and let the page show through the gap.
            enter = slideInVertically(
                spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                    visibilityThreshold = IntOffset.VisibilityThreshold,
                ),
            ) { it },
            exit = slideOutVertically(motion.fastSpatialSpec()) { it },
        ) {
            Column {
                BrowserPageMenu(
                    state = state,
                    viewModel = viewModel,
                    host = blockingHost,
                    blockingSettings = blockingSettings,
                    onAdsTrackersChange = onAdsTrackersChange,
                    onCookieBannersChange = { on ->
                        blockingHost?.let { onSiteBlockingChange(BlockCategory.COOKIE_BANNERS, on) }
                    },
                    permissions = permissions,
                    translationRules = translationRules,
                    canTranslatePage = canTranslatePage,
                    onTranslationRuleChange = onTranslationRuleChange,
                    signedIn = signedIn,
                    canPin = canPin,
                    pinAvailable = pinAvailable,
                    onFind = onFind,
                    onShare = onShare,
                    onSendToDevice = onSendToDevice,
                    onOpenDownloads = onOpenDownloads,
                    extras = menuExtras,
                    onManageExtensions = onManageExtensions,
                    onPin = onPin,
                    canAddEssential = canAddEssential,
                    isEssential = isEssential,
                    essentialsFull = essentialsFull,
                    onToggleEssential = onToggleEssential,
                    translation = translation,
                    onTranslateRow = onTranslateRow,
                    onDismiss = viewModel::collapseMenu,
                    onOpenPage = viewModel::openMenuPage,
                    onBackToMenu = viewModel::backToMenu,
                    splitActive = splitActive,
                    keepOpen = keepOpen,
                    onToggleKeepOpen = onToggleKeepOpen,
                    onSplitView = onSplitView,
                    onSwapSplit = { onceMenuIsGone { swapNow() } },
                    onSeparateSplit = { onceMenuIsGone { separateNow() } },
                    // A split's bar has room for the address only: the rest of the
                    // row (back, forward, reload, stop) stands in its menu.
                    addressRow = if (!splitBar) null else {
                        {
                            val closing = { action: () -> Unit ->
                                viewModel.collapseMenu()
                                action()
                            }
                            NavBar(
                                canGoBack = state.canStepBack || canReturnToOpener,
                                canGoForward = state.canGoForward,
                                effectiveUrl = effectiveUrl,
                                pageFailed = state.pageError != null,
                                certificateException = state.loadedUnderCertificateException,
                                title = state.currentTitle,
                                isLoading = state.isLoading,
                                progress = { currentProgress },
                                onBack = { closing(if (state.canStepBack) onBack else onReturnToOpener) },
                                onForward = { closing(onForward) },
                                backHistory = backHistory?.after(viewModel::collapseMenu),
                                forwardHistory = forwardHistory?.after(viewModel::collapseMenu),
                                onReload = { closing(onReload) },
                                onStop = { closing(onStop) },
                                onHardReload = { closing(onHardReload) },
                                onReloadWithoutBlocking = if (canReloadWithoutBlocking) {
                                    { closing(onReloadWithoutBlocking) }
                                } else {
                                    null
                                },
                                onCopyLink = onCopyLink.takeIf { effectiveUrl.isNotEmpty() },
                                onBeginAddressEdit = onBeginAddressEdit,
                                barColor = barColor,
                                inMenu = true,
                            )
                        }
                    },
                )
                if (splitBarAtTop) {
                    Spacer(Modifier.fillMaxWidth().background(zen.grouped).navigationBarsPadding())
                }
            }
        }

        // Part of the address editing state, on the same sheet as the bar: the
        // list grows up out of it and goes away with the field. Its rows stay
        // in place while their text changes, so an answer that arrives only
        // adds rows to what is already on screen.
        val suggestionMs = if (rememberReducedMotion()) 0 else SuggestionMs
        // The essentials, above the field until something is typed.
        AnimatedVisibility(
            visible = showsEssentials,
            // On a blank page they ride up with the sheet they stand on.
            modifier = Modifier.weight(1f, fill = false).graphicsLayer { translationY = riseOffset() },
            enter = fadeIn(animationSpec = motion.fastEffectsSpec()) +
                expandVertically(animationSpec = tween(suggestionMs), expandFrom = Alignment.Bottom),
            exit = fadeOut(animationSpec = motion.fastEffectsSpec()) +
                shrinkVertically(animationSpec = tween(suggestionMs), shrinkTowards = Alignment.Bottom),
        ) {
            SearchEssentialsGrid(
                essentials = essentials,
                tileHeight = 50.dp,
                onOpen = { onOpenEssential(it.url) },
                onRemove = onRemoveEssential,
                modifier = Modifier
                    .widthIn(max = ZenLayout.MaxContentWidth + 32.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(EssentialsLayerPadding),
            )
        }
        AnimatedVisibility(
            visible = state.isAddressFocused && state.suggestionRows.isNotEmpty() && !showsEssentials,
            modifier = Modifier.weight(1f, fill = false).graphicsLayer { translationY = riseOffset() },
            enter = fadeIn(animationSpec = motion.fastEffectsSpec()) +
                expandVertically(
                    animationSpec = tween(suggestionMs),
                    expandFrom = Alignment.Bottom,
                ),
            exit = fadeOut(animationSpec = motion.fastEffectsSpec()) +
                shrinkVertically(
                    animationSpec = tween(suggestionMs),
                    shrinkTowards = Alignment.Bottom,
                ),
        ) {
            SuggestionPanel(
                rows = state.suggestionRows,
                barBelow = !splitBarAtTop,
                sheetColor = sheetColor.copy(alpha = 1f),
                motionMs = suggestionMs,
                onSelectVisit = onPickVisit,
                onSelect = onPickSuggestion,
                onSelectTyped = onSubmitAddress,
                onStopSuggesting = viewModel::stopSuggesting,
                onComplete = { text ->
                    onAddressTextChange(TextFieldValue(text, TextRange(text.length)))
                },
                modifier = Modifier
                    .widthIn(max = ZenLayout.MaxContentWidth + 32.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                // The bar area has its own ground already (the page ends above
                // it). This fill sits behind the tinted glass surfaces, which
                // bring the page's own pixels; it is what shows through the
                // gaps between them and the tier-0 fallback.
                .drawBehind {
                    val fade = 1f - sheetAlpha
                    // On the browser's own bar the ground under the strip
                    // (`barGround`) shows through instead. A split's bar
                    // floats over its pane, so it paints no strip of its own.
                    if (!splitBar && fade > 0f && barGlow == null) drawRect(zen.background, alpha = fade)
                    // Under the open menu the controls stand on the sheet's
                    // colour themselves, reaching a hair up under the sheet:
                    // the ground below is laid out in dp and the rows in
                    // rounded pixels, and the page's scrim must not show
                    // through a pixel left between them. In minimal mode the
                    // upper row stands over the page anyway.
                    if (barGlow != null && barGlow.menu > 0f) {
                        val overlap = 1.dp.toPx()
                        drawRect(
                            barGlow.menuGround,
                            topLeft = Offset(0f, -overlap),
                            size = Size(size.width, size.height + overlap),
                            alpha = barGlow.menu,
                        )
                    }
                    // Minimal controls: the loading fill above the dock, with the
                    // same progress as the upper row's. A 2dp line needs a
                    // stronger ink than the bar's wide fill to be seen at all.
                    if (hidesTopBar && !compactBar && dockFillAlpha.value > 0f) {
                        drawRect(
                            color = zen.ink.copy(alpha = 0.4f * dockFillAlpha.value),
                            size = Size(size.width * dockFillWidth.value, 2.dp.toPx()),
                        )
                    }
                }
                // The strip is painted full width; the controls in it keep to
                // the centred column.
                .wrapContentWidth()
                .widthIn(max = ZenLayout.MaxContentWidth + 32.dp)
                // The background starts above the address row: it should not end
                // hard against it.
                .padding(start = 16.dp, end = 16.dp, top = if (splitBar) 0.dp else TopGap)
                .onGloballyPositioned { onControlsTop(it.boundsInWindow().top) },
        ) {
            // The bar turns into the composer in place. In minimal mode the
            // upper slot comes back while the address is edited, and while the
            // menu is open: the bar then reads as in standard mode, over the
            // page rather than taking room from it. A split's active bar only
            // shows this row while the address is edited: its resting row is
            // the one-row dock below.
            AnimatedVisibility(
                visible = if (splitBar) state.isAddressFocused else (!hidesTopBar || state.menuExpanded),
                enter = fadeIn(motion.fastEffectsSpec()) +
                    expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Bottom),
                exit = fadeOut(motion.fastEffectsSpec()) +
                    shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Bottom),
            ) {
                // The row gap goes and comes with the row, so the hidden row
                // leaves no gap above the dock.
                // A blank page's field rides up on its sheet; the empty bar it
                // replaces is never seen on the way.
                Crossfade(
                    targetState = state.isAddressFocused,
                    animationSpec = if (blank) snap() else tween(BarMorphMs),
                    modifier = Modifier
                        .padding(bottom = BetweenRows)
                        .graphicsLayer { translationY = riseOffset() },
                    label = "addressBar",
                ) { composing ->
                    if (composing) {
                        ComposerBar(
                            addressText = addressText,
                            onAddressTextChange = onAddressTextChange,
                            focusRequester = focusRequester,
                            onAddressFocusedChange = onAddressFocusedChange,
                            onSubmitAddress = onSubmitAddress,
                            onCancel = onCancelAddressEdit,
                            barColor = barColor,
                            isPrivate = isPrivate,
                            onTogglePrivate = onTogglePrivate,
                            onImageSearch = onImageSearch,
                        )
                    } else {
                        if (!splitBar) {
                            SwipeableNavBar(swipe = swipe, peeks = barFull, swipes = !minimized) {
                                NavBar(
                                    pillSwipes = Modifier.pillSwipes(swipe, active = minimized),
                                    canGoBack = state.canStepBack || canReturnToOpener,
                                    canGoForward = state.canGoForward,
                                    effectiveUrl = effectiveUrl,
                                    pageFailed = state.pageError != null,
                                    certificateException = state.loadedUnderCertificateException,
                                    title = state.currentTitle,
                                    isLoading = state.isLoading,
                                    progress = { currentProgress },
                                    onBack = if (state.canStepBack) onBack else onReturnToOpener,
                                    onForward = onForward,
                                    backHistory = backHistory,
                                    forwardHistory = forwardHistory,
                                    onReload = onReload,
                                    onStop = onStop,
                                    onHardReload = onHardReload,
                                    onReloadWithoutBlocking = if (canReloadWithoutBlocking) {
                                        onReloadWithoutBlocking
                                    } else {
                                        null
                                    },
                                    onCopyLink = onCopyLink.takeIf { state.menuExpanded && effectiveUrl.isNotEmpty() },
                                    onBeginAddressEdit = onBeginAddressEdit,
                                    barColor = barColor,
                                    mini = mini,
                                    minimized = minimized,
                                    onExpand = onExpand,
                                )
                            }
                        }
                    }
                }
            }

            if (splitBar) {
                if (!state.isAddressFocused) {
                    AddressDockRow(
                        minimized = minimized,
                        mini = mini,
                        state = state,
                        progress = { currentProgress },
                        effectiveUrl = effectiveUrl,
                        locked = locked,
                        pageCount = pageCount,
                        onOpenPages = onOpenPages,
                        onBeginAddressEdit = onBeginAddressEdit,
                        onToggleMenu = {
                            if (state.menuExpanded) {
                                viewModel.collapseMenu()
                            } else {
                                beforeMenu { viewModel.toggleMenu() }
                            }
                        },
                        onExpand = onExpand,
                        onPillDrag = onPillDrag,
                        swipe = swipe,
                        reduceMotion = reducedMotion,
                    )
                }
            } else {
            val navigationInset = dockNavigationInset()
            val keyboard = WindowInsets.ime
            val dockAlpha by animateFloatAsState(
                targetValue = if (state.isAddressFocused) 0f else 1f,
                animationSpec = tween(BarMorphMs),
                label = "dockAlpha",
            )
            // The dock's room stays when the composer takes over: the keyboard
            // uses it up as it rises, so the bar holds its place until the keys
            // reach it and goes up in one move, never down first. Once it rides
            // them, only a small gap keeps the row off the keys.
            val pillGap = pillBottomGap()
            Box(
                Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    // The dock stands as high as the overview's (a row gap over the
                    // bottom gap), and `collapsedBarHeight` reserves exactly this:
                    // any more and the controls would ride up over the page.
                    val full = (PageDockSide + RowGap + barBottomGap(navigationInset)).roundToPx()
                    // The row above already ends in its own gap, which counts
                    // towards the pill's.
                    val folded = if (compactBar) {
                        (MiniPillHeight + pillGap).roundToPx()
                    } else {
                        (pillGap - BetweenRows).roundToPx()
                    }
                    val resting = (full + (folded - full) * mini()).roundToInt()
                    val lifted = if (ridesKeyboard) keyboard.getBottom(this) else 0
                    val height = if (lifted > 0) maxOf(resting - lifted, 8.dp.roundToPx()) else resting
                    layout(constraints.maxWidth, height) { placeable.place(0, 0) }
                },
            ) {
                if (compactBar && dockAlpha > 0f) {
                    val standIn = LocalDockStandIn.current
                    AddressDockRow(
                        look = AddressDockLook.Page,
                        modifier = Modifier.graphicsLayer { alpha = dockAlpha },
                        // The menu's own row is back right above it.
                        reach = if (state.menuExpanded || minimized) 0.dp else DockSwipeReach,
                        standIn = standIn,
                        minimized = minimized,
                        mini = mini,
                        state = state,
                        progress = { currentProgress },
                        effectiveUrl = effectiveUrl,
                        locked = locked,
                        pageCount = pageCount,
                        onOpenPages = onOpenPages,
                        onBeginAddressEdit = onBeginAddressEdit,
                        onToggleMenu = {
                            if (state.menuExpanded) {
                                viewModel.collapseMenu()
                            } else {
                                beforeMenu { viewModel.toggleMenu() }
                            }
                        },
                        onExpand = onExpand,
                        onPillDrag = null,
                        swipe = swipe,
                        reduceMotion = reducedMotion,
                    )
                } else if (dockAlpha > 0f && !dockGone) {
                    val standIn = LocalDockStandIn.current
                    val dock: @Composable () -> Unit = {
                        Dock(
                            modifier = Modifier.graphicsLayer {
                                // Fades out in the first part of the fold, and
                                // sinks a little as it goes.
                                val fold = mini()
                                alpha = if (standIn) 0f else dockAlpha * (1f - fold * 1.6f).coerceIn(0f, 1f)
                                translationY = PageDockSide.toPx() * 0.35f * fold
                            },
                            ink = zen.ink,
                            pageCount = pageCount,
                            onOpenPages = onOpenPages,
                            onNewPage = onNewPage,
                            onClose = onClose,
                            leavesToSpaces = leavesToSpaces,
                            menuOpen = state.menuExpanded,
                            onToggleMenu = {
                                if (state.menuExpanded) {
                                    viewModel.collapseMenu()
                                } else {
                                    beforeMenu { viewModel.toggleMenu() }
                                }
                            },
                        )
                    }
                    if (hidesTopBar) {
                        // Minimal controls: the dock is the only chrome, so the page
                        // switch and the pull up to the pages are dragged on it.
                        // It stays still — only the page moves — and its touch
                        // area starts a little above it, where the bar would be;
                        // not while the menu's row is back right above it.
                        val reach = if (state.menuExpanded) 0.dp else DockSwipeReach
                        SwipeTouchArea(
                            swipe = swipe,
                            allowsUp = true,
                            modifier = Modifier.reachingUp(reach),
                        ) {
                            Box(Modifier.padding(top = reach)) { dock() }
                        }
                    } else {
                        dock()
                    }
                }
            }
            }
        }
    }
}

/** The measures of an [AddressDockRow]: in a split's pane, and under a whole page. */
private enum class AddressDockLook(
    val rowHeight: Dp,
    val pillHeight: Dp,
    val pillTextSize: Float,
    val pillPadding: Dp,
    /** Pulls the side buttons inwards, onto the ordinary dock's. */
    val inset: Dp,
    /** What stays free between the widest pill and the side buttons. */
    val gap: Dp,
) {
    Split(SplitActiveBarHeightDp.dp, SplitPillHeightDp.dp, 11.5f, 10.dp, 0.dp, 0.dp),

    /** Folds into the same pill as the standard bar. */
    Page(PageDockSide, MiniPillHeight, 13f, MiniPillPadding, DockInset, 10.dp),
    ;

    val pillTextScale get() = pillTextSize / SplitBarTextSize.value
}

/**
 * One row with everything in it: page count, the address pill, the page menu.
 * A split's active bar, and any page's with the compact controls. Scrolled away
 * it folds into the small pill (tap expands, a drag from a split's upper
 * half's pill feeds the handle).
 */
@Composable
private fun AddressDockRow(
    minimized: Boolean,
    /** 0 for the full row, 1 for the pill: the bar's own spring. Read while laying out. */
    mini: () -> Float,
    state: MiniBrowserViewModel.State,
    progress: () -> Float,
    effectiveUrl: String,
    /** A locked private half: its address stays to itself. */
    locked: Boolean,
    pageCount: Int,
    onOpenPages: () -> Unit,
    onBeginAddressEdit: () -> Unit,
    onToggleMenu: () -> Unit,
    onExpand: () -> Unit,
    onPillDrag: ((SplitPillDrag) -> Unit)?,
    swipe: PageSwipe,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    look: AddressDockLook = AddressDockLook.Split,
    /** How far above the row its swipes start. */
    reach: Dp = 0.dp,
    /** The overview's dock still stands in for this row: only its place is kept. */
    standIn: Boolean = false,
) {
    val addressPadding = if (look == AddressDockLook.Split) 12.dp else SplitBarPadding
    val zen = LocalZenColors.current
    // See-through over the pane's tinted ground, as on the ordinary bar; under
    // the open menu the solid fill of the sheet's rows, as there too.
    val fill by animateColorAsState(
        targetValue = if (state.menuExpanded) zenListSegmentColor() else BarGlowLook.pane(zen.isDark),
        animationSpec = tween(if (reduceMotion) 0 else MenuCoverMs),
        label = "splitBarFill",
    )
    // The open menu's last row is the whole address row: the pill makes way.
    val pillAlpha by animateFloatAsState(
        targetValue = if (state.menuExpanded || standIn) 0f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else MenuCoverMs),
        label = "splitBarPill",
    )
    val domain = if (locked) {
        stringResource(R.string.kept_private_tab)
    } else if (effectiveUrl.isNotEmpty()) {
        addressDisplay(effectiveUrl)
    } else {
        stringResource(R.string.browser_search_placeholder)
    }
    // One capsule and one label for both states: the capsule's size, the
    // label's scale and the side buttons' fade follow [mini], so the row
    // folds into the pill the way the normal bar does, never swapped in.
    val measurer = rememberTextMeasurer()
    // Measured with the theme's text style, as the [Text] below draws it.
    val labelStyle = LocalTextStyle.current.merge(
        TextStyle(fontSize = SplitBarTextSize, fontWeight = FontWeight.SemiBold),
    )
    val labelWidth = remember(domain, labelStyle) {
        measurer.measure(domain, labelStyle, softWrap = false, maxLines = 1).size.width
    }
    val pressed = remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed.value && minimized) 1.1f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else 110),
        label = "splitBarPress",
    )
    val sidesGone by remember { derivedStateOf { mini() >= 0.999f } }
    val sideLayer = Modifier.graphicsLayer {
        val p = mini()
        alpha = if (standIn) 0f else (1f - p * 1.6f).coerceIn(0f, 1f)
        val scale = 1f - 0.3f * p
        scaleX = scale
        scaleY = scale
    }
    val sideSemantics = if (minimized) Modifier.clearAndSetSemantics {} else Modifier
    // Under a whole page the buttons stay and only the address goes with the
    // finger, fading before it reaches them. A split's row moves as a whole.
    val slides = look == AddressDockLook.Page
    var rowWidth by remember { mutableIntStateOf(0) }
    val currentSwipe by rememberUpdatedState(swipe)
    val travel = { rowWidth * 0.62f }
    val slide = {
        val span = currentSwipe.span()
        if (!slides || minimized || span <= 0f) 0f else currentSwipe.offset() * travel() / span
    }
    val share = { offset: Float -> (1f - abs(offset) / (rowWidth * 0.3f).coerceAtLeast(1f)).coerceIn(0f, 1f) }
    // A long address reaches the buttons before it has faded: cut off there.
    val clearOfSides = Modifier.drawWithContent {
        if (slide() == 0f) {
            drawContent()
        } else {
            val air = (rowWidth - size.width) / 2 - PageDockSide.toPx()
            clipRect(left = -air, right = size.width + air) { this@drawWithContent.drawContent() }
        }
    }
    SwipeTouchArea(
        swipe = swipe,
        allowsUp = true,
        enabled = !minimized,
        modifier = modifier.reachingUp(reach),
    ) {
        Box(
            modifier = Modifier
                .padding(top = reach)
                .fillMaxWidth()
                .padding(horizontal = look.inset)
                .onSizeChanged { rowWidth = it.width }
                .layout { measurable, constraints ->
                    val full = look.rowHeight.toPx()
                    val pill = look.pillHeight.toPx()
                    val h = (full + (pill - full) * mini()).roundToInt()
                    val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                    layout(placeable.width, h) { placeable.place(0, 0) }
                },
        ) {
            if (!sidesGone) {
                val pagesDescription = pluralStringResource(R.plurals.browser_page_count, pageCount, pageCount)
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .wrapContentHeight(unbounded = true)
                        .then(sideLayer)
                        .then(sideSemantics),
                ) {
                    DockButton(
                        icon = Icons.Outlined.Add,
                        description = pagesDescription,
                        tint = zen.ink,
                        width = PageDockSide,
                        height = PageDockSide,
                        onClick = { if (!minimized) onOpenPages() },
                        container = fill,
                        face = { color -> PageCountBadge(count = pageCount, color = color, small = true) },
                    )
                }
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .wrapContentHeight(unbounded = true)
                        .then(sideLayer)
                        .then(sideSemantics),
                ) {
                    DockButton(
                        icon = if (state.menuExpanded) Icons.Outlined.Close else Icons.Outlined.MoreVert,
                        description = stringResource(
                            if (state.menuExpanded) R.string.browser_close_menu else R.string.browser_more,
                        ),
                        tint = zen.ink,
                        width = PageDockSide,
                        height = PageDockSide,
                        onClick = { if (!minimized) onToggleMenu() },
                        container = fill,
                    )
                }
            }
            if (slides && !minimized) {
                swipe.previous?.let { peek ->
                    AddressDockPeek(peek, fill, Modifier.align(Alignment.Center).then(clearOfSides).graphicsLayer {
                        val offset = slide()
                        translationX = offset - travel()
                        alpha = if (offset > 0f) share(translationX) else 0f
                    })
                }
                swipe.next?.let { peek ->
                    AddressDockPeek(peek, fill, Modifier.align(Alignment.Center).then(clearOfSides).graphicsLayer {
                        val offset = slide()
                        translationX = offset + travel()
                        alpha = if (offset < 0f) share(translationX) else 0f
                    })
                }
            }
            val touch = if (minimized) {
                splitPillGesture(domain, onExpand, onPillDrag, enabled = true, pressed = pressed)
            } else {
                Modifier.clickable(enabled = !state.menuExpanded, onClick = onBeginAddressEdit)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .then(clearOfSides)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                        val offset = slide()
                        translationX = offset
                        alpha = pillAlpha * share(offset)
                    }
                    .then(if (state.menuExpanded) Modifier.clearAndSetSemantics { } else Modifier)
                    .layout { measurable, constraints ->
                        val p = mini()
                        val room = (constraints.maxWidth - 2 * (PageDockSide + look.gap).roundToPx()).coerceAtLeast(0)
                        val fullW = (labelWidth + 2 * addressPadding.roundToPx() + 1)
                            .coerceIn(96.dp.roundToPx(), maxOf(96.dp.roundToPx(), minOf(AddressDockMaxWidth.roundToPx(), room)))
                        val pillW = (labelWidth * look.pillTextScale + 2 * look.pillPadding.toPx() + 1)
                            .roundToInt()
                            .coerceAtMost(minOf(AddressDockMaxWidth.roundToPx(), constraints.maxWidth))
                        val w = (fullW + (pillW - fullW) * p).roundToInt()
                        val fullH = 40.dp.toPx()
                        val h = (fullH + (look.pillHeight.toPx() - fullH) * p).roundToInt()
                        val placeable = measurable.measure(Constraints.fixed(w, h))
                        layout(w, h) { placeable.place(0, 0) }
                    }
                    .clip(RoundedCornerShape(50))
                    .background(fill)
                    .loadingFill(state.isLoading, progress)
                    .pillSwipes(swipe, active = minimized && onPillDrag == null)
                    .then(touch),
            ) {
                Text(
                    text = domain,
                    color = if (effectiveUrl.isEmpty()) zen.ink.copy(alpha = 0.6f) else zen.ink,
                    fontSize = SplitBarTextSize,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.layout { measurable, constraints ->
                        val p = mini()
                        val scale = 1f + (look.pillTextScale - 1f) * p
                        val padding = addressPadding.toPx() + (look.pillPadding.toPx() - addressPadding.toPx()) * p
                        val maxW = ((constraints.maxWidth - 2 * padding) / scale).toInt().coerceAtLeast(0)
                        val placeable = measurable.measure(Constraints(maxWidth = maxW))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeWithLayer(
                                (constraints.maxWidth - placeable.width) / 2,
                                (constraints.maxHeight - placeable.height) / 2,
                            ) {
                                scaleX = scale
                                scaleY = scale
                            }
                        }
                    },
                )
            }
        }
    }
}

/** The pill that comes in beside an [AddressDockRow]'s: the neighbour's address, or a new page's plus. */
@Composable
private fun AddressDockPeek(peek: PeekBar, fill: Color, modifier: Modifier) {
    val zen = LocalZenColors.current
    Box(
        modifier = modifier
            .clearAndSetSemantics { }
            .height(40.dp)
            // Never under the side buttons, whatever its address.
            .padding(horizontal = PageDockSide + AddressDockLook.Page.gap)
            .widthIn(min = 96.dp, max = AddressDockMaxWidth)
            .clip(RoundedCornerShape(50))
            .background(fill)
            .padding(horizontal = SplitBarPadding),
        contentAlignment = Alignment.Center,
    ) {
        if (peek.url == null) {
            Icon(Icons.Outlined.Add, contentDescription = null, tint = zen.ink, modifier = Modifier.size(20.dp))
        } else {
            Text(
                // A locked private page comes without an address.
                text = if (peek.url.isNotEmpty()) {
                    addressDisplay(peek.url)
                } else {
                    peek.title.ifEmpty { stringResource(R.string.browser_search_placeholder) }
                },
                color = zen.ink,
                fontSize = SplitBarTextSize,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                softWrap = false,
            )
        }
    }
}

/** The address in an [AddressDockRow] at full size. */
private val SplitBarTextSize = 15.sp
private val SplitBarPadding = 16.dp
/** How wide a long address may make its pill. */
private val AddressDockMaxWidth = 220.dp

/**
 * The browser's bar over a loaded page, drawn by the real [NavBar] and [Dock]
 * with nothing to do on a tap: the onboarding's picture of the browser stays
 * the browser as it is. Wrap it in `ZenTheme(darkTheme = …)` for the page, as
 * the screen does.
 */
@Composable
internal fun MiniBrowserBarPicture(
    url: String,
    title: String,
    pageCount: Int,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(barColor)
            .padding(start = 16.dp, end = 16.dp, top = TopGap, bottom = MinBottomGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
    ) {
        NavBar(
            canGoBack = true,
            canGoForward = false,
            effectiveUrl = url,
            title = title,
            isLoading = false,
            progress = { 0f },
            onBack = {},
            onForward = {},
            onReload = {},
            onStop = {},
            onBeginAddressEdit = {},
            barColor = barColor,
        )
        Dock(
            ink = zen.ink,
            pageCount = pageCount,
            onOpenPages = {},
            onNewPage = {},
            onClose = {},
        )
    }
}

/**
 * The search layer as it opens on a new page, drawn by the real sheet and
 * [ComposerBar] with the field shut: the settings page's picture of the
 * essentials is the layer itself. It is laid out at the screen's width and
 * scaled into the space it gets, so the proportions stay the real ones. The
 * [grid] gets the modifier that places it as in the layer.
 */
@Composable
internal fun SearchLayerPicture(
    modifier: Modifier = Modifier,
    grid: @Composable (Modifier) -> Unit,
) {
    val zen = LocalZenColors.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val layoutWidth = minOf(screenWidth, ZenLayout.MaxContentWidth + 32.dp)
    val barColor = zen.background.nudgedForBar()
    val sheetColor = zen.sheet
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val scale = (maxWidth / layoutWidth).coerceAtMost(1f)
        Column(
            modifier = Modifier
                .layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints.fixedWidth(layoutWidth.roundToPx()))
                    layout((placeable.width * scale).roundToInt(), (placeable.height * scale).roundToInt()) {
                        placeable.placeWithLayer(0, 0) {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                    }
                }
                .clipToBounds()
                .drawBehind {
                    // The sheet's round top; below, it runs on past the edge.
                    drawRoundRect(
                        color = sheetColor,
                        size = Size(size.width, size.height + SuggestionSheetCornerOpen.toPx()),
                        cornerRadius = CornerRadius(SuggestionSheetCornerOpen.toPx()),
                    )
                }
                .padding(top = SuggestionSheetTopInset),
        ) {
            grid(Modifier.fillMaxWidth().padding(EssentialsLayerPadding))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = TopGap, bottom = 16.dp)
                    .clearAndSetSemantics {},
            ) {
                ComposerBar(
                    addressText = TextFieldValue(""),
                    onAddressTextChange = {},
                    focusRequester = remember { FocusRequester() },
                    onAddressFocusedChange = {},
                    onSubmitAddress = {},
                    onCancel = {},
                    barColor = barColor,
                    isPrivate = false,
                    onTogglePrivate = {},
                )
                // A picture: the field takes no focus and the buttons do nothing.
                Box(
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent().changes.forEach { it.consume() }
                                }
                            }
                        },
                )
            }
        }
    }
}

/** The essentials' place in the search layer, with the larger gap to the bar. */
private val EssentialsLayerPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 14.dp)

/** The menu grows out of its button, next to the reload at the bar's end. */
private val MenuGrowOrigin = TransformOrigin(0.85f, 1f)

/** How long the suggestion list takes to resize or fade a row in. */
private const val SuggestionMs = 260

/** The sheet under the suggestions and the bar while the address is edited. */
private val SuggestionSheetCornerFolded = 36.dp
/** With the list up, a sheet's full round top. */
private val SuggestionSheetCornerOpen = 44.dp
/** Air above the first suggestion, inside the sheet. */
private val SuggestionSheetTopInset = 14.dp
/** How far the sheet runs on below the bar: past the keyboard, off the screen. */
private val SuggestionSheetRunout = 700.dp

/**
 * A pane in the bar: the glass the dock buttons wear too, with no shadow.
 */
@Composable
private fun Modifier.pane(shape: Shape, pageColor: Color, onGlass: Boolean = false): Modifier {
    // On the browser's bar: a plain see-through fill over the tinted ground
    // (see `BarGlow`). Elsewhere the milky fill.
    val glow = LocalBarGlow.current
    if (glow != null && !onGlass) return barPane({ shape }, LocalZenColors.current.isDark)
    // Opaque, unlike the see-through lift: the bar sits right over page text.
    return clip(shape).background(LocalZenColors.current.chrome, shape)
}

/** Height of the chrome's rows, without the air below the dock. */
internal fun pageBottomBand(navigationInset: Dp, minimal: Boolean = false): Dp =
    collapsedBarHeight(minimal) + barBottomGap(navigationInset)

/** The page's room under the folded chrome: the pill, the air above it and
 *  [pillGap] below it. */
internal fun minimizedBarHeight(pillGap: Dp): Dp = TopGap + MiniPillHeight + pillGap

/**
 * Air between the pill and the screen edge, as little as the system allows.
 * Over tappable buttons (three-button navigation, a taskbar) it stands just
 * clear of them. With gestures it sits right above the handle, which lies in
 * the middle of the navigation inset. That is inside the strip where the
 * system takes swipes for itself, which is much deeper than the handle: a tap
 * on the pill still arrives, a swipe may go to the system.
 */
internal fun pillBottomGap(navigation: Dp, tappable: Dp): Dp =
    if (tappable > 0.dp) {
        maxOf(navigation, tappable) + PillButtonGap
    } else {
        (navigation / 2 + PillHandleGap).coerceAtLeast(PillMinBottomGap)
    }

@Composable
internal fun pillBottomGap(): Dp = pillBottomGap(
    navigation = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    tappable = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding(),
)

/**
 * Height of the browser's chrome at rest, without the air below the dock: the
 * upper row and its gap normally, the dock alone in minimal mode.
 */
internal fun collapsedBarHeight(minimal: Boolean): Dp =
    if (minimal) TopGap + PageDockSide + RowGap else TopGap + BarHeight + BetweenRows + PageDockSide + RowGap

// MARK: - Swipe between pages

/** What the address bar needs for the swipe between pages. */
internal class PageSwipe(
    /** How far the page has moved, in pixels. */
    val offset: () -> Float,
    /** One page plus the gap: the distance a full swipe travels. */
    val span: () -> Float,
    val previous: PeekBar?,
    val next: PeekBar?,
    val onStart: () -> Unit,
    val onDrag: (Float) -> Unit,
    /** The finger let go, at this speed in pixels per second. */
    val onEnd: (Float) -> Unit,
    /** The system took the finger away: the page goes back to its place. */
    val onCancel: () -> Unit,
    /** A pull upwards on the bar: the page follows the finger from the first point on. */
    val onPullStart: () -> Unit = {},
    /** How far the finger has moved since the pull took over, in window pixels. */
    val onPullChange: (Offset) -> Unit = {},
    val onPullEnd: (PagePullEnd) -> Unit = {},
)

/** How a pull upwards on the address bar ended. */
internal class PagePullEnd(
    val translation: Offset,
    /** Pixels per second; negative is upwards. */
    val velocity: Float,
    /** The system took the finger away. */
    val cancelled: Boolean,
)

/**
 * When a swipe on the address bar turns the page, as plain numbers so it can
 * be tested without a gesture. Mirrors the iOS `swipeGesture`: iOS compares
 * SwiftUI's predicted end translation against half the bar; the same question
 * is asked here from the finger's speed, so the rule reads the same on every
 * screen density (`1200 px/s` did not).
 */
internal object PageSwipeMotion {
    /**
     * The coast a released swipe is projected through, in seconds — the half
     * second SwiftUI's predicted end translation assumes.
     */
    const val CoastSeconds = 0.5f

    /**
     * Whether a swipe that has moved [movedPx] and is let go at [velocityPx]
     * turns the page: it passed half the page, or would have passed it with
     * the coast the finger's speed carries.
     */
    fun leaves(movedPx: Float, velocityPx: Float, spanPx: Float): Boolean {
        if (spanPx <= 0f) return false
        val half = spanPx * 0.5f
        if (abs(movedPx) > half) return true
        val projected = movedPx + velocityPx * CoastSeconds
        return abs(projected) > half && (projected < 0f) == (movedPx < 0f)
    }
}

/**
 * Which way a drag on the chrome is going, as plain numbers so it can be
 * tested without a gesture. The same rule the bar has always used: up (only
 * where the page may be pulled into the overview) unless the finger is mostly
 * sideways.
 */
internal object ChromeSwipe {
    enum class Drag { None, Sideways, Up }

    fun classify(dx: Float, dy: Float, allowsUp: Boolean): Drag {
        if (allowsUp && dy < 0f && abs(dy) > abs(dx)) return Drag.Up
        if (abs(dx) > abs(dy) * 1.2f) return Drag.Sideways
        return Drag.None
    }
}

/** How far up the menu sheet's row is pulled before the pages open, and how fast a shorter throw has to be. */
private val SheetNavPullDistance = 32.dp
private val SheetNavPullVelocity = 350.dp

/**
 * The page switch for the menu sheet's navigation row. Sideways it is the
 * bar's own: the page behind the sheet follows, and the sheet goes down once
 * the swipe turns the page. Upwards the page does not follow, as the sheet is
 * over it: past a short pull, or on a throw, the sheet goes down and the pages
 * open the way the dock's button opens them.
 */
@Composable
private fun sheetNavSwipe(
    swipe: PageSwipe,
    onOpenPages: () -> Unit,
    onCloseMenu: () -> Unit,
): PageSwipe {
    val density = LocalDensity.current
    val pullDistance = with(density) { SheetNavPullDistance.toPx() }
    val pullVelocity = with(density) { SheetNavPullVelocity.toPx() }
    var opened by remember { mutableStateOf(false) }
    fun openPages() {
        if (opened) return
        opened = true
        onCloseMenu()
        onOpenPages()
    }
    return PageSwipe(
        offset = swipe.offset,
        span = swipe.span,
        previous = swipe.previous,
        next = swipe.next,
        onStart = swipe.onStart,
        onDrag = swipe.onDrag,
        onEnd = { velocity ->
            val moved = swipe.offset()
            val target = if (moved < 0f) swipe.next else swipe.previous
            if (target != null && PageSwipeMotion.leaves(moved, velocity, swipe.span())) onCloseMenu()
            swipe.onEnd(velocity)
        },
        onCancel = swipe.onCancel,
        onPullStart = {},
        onPullChange = { moved -> if (-moved.y > pullDistance) openPages() },
        onPullEnd = { end -> if (!end.cancelled && end.velocity < -pullVelocity) openPages() },
    )
}

/** A neighbour's bar: what it shows when it is the real one. No address means the new page past the last one. */
internal data class PeekBar(
    val url: String?,
    val title: String,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
)

/** The bars beside this one wait off the edges and follow the finger. */
@Composable
private fun SwipeableNavBar(
    swipe: PageSwipe,
    /** Only the full bar swipes between pages; the pill and the way to it
     *  carry no neighbours, which would hold the row at the full height. */
    peeks: Boolean = true,
    /** False for the pill: the row is as wide as the screen, and the page
     *  beside the pill must keep its touches (a banner's buttons). The pill
     *  swipes on its own ([pillSwipes]) and stays in its place. */
    swipes: Boolean = true,
    bar: @Composable () -> Unit,
) {
    val current by rememberUpdatedState(swipe)
    var barWidth by remember { mutableIntStateOf(0) }
    val gap = with(LocalDensity.current) { BarPeekGap.toPx() }
    fun barOffset(): Float {
        if (!swipes) return 0f
        val span = current.span()
        return if (span > 0f) current.offset() * (barWidth + gap) / span else current.offset()
    }
    // On a wide screen (a tablet, a phone held sideways) the bar ends far from
    // the screen's edges. What waits beside it would pop up in the middle of
    // the page and vanish there again, so there the bars fade into each other
    // and a new page brings no pill.
    val floatMargin = with(LocalDensity.current) { 120.dp.toPx() }
    fun floats(): Boolean = barWidth > 0 && current.span() - barWidth > floatMargin
    fun progress(): Float {
        val span = current.span()
        return if (span > 0f) (abs(current.offset()) / span).coerceIn(0f, 1f) else 0f
    }
    fun peekAlpha(): Float = when {
        current.offset() == 0f -> 0f
        floats() -> progress()
        else -> 1f
    }
    SwipeTouchArea(
        swipe = swipe,
        allowsUp = true,
        enabled = swipes,
        modifier = Modifier.onSizeChanged { barWidth = it.width },
    ) {
        if (peeks) swipe.previous?.let { peek ->
            PeekNavBar(
                peek,
                Modifier.graphicsLayer {
                    translationX = barOffset() - (barWidth + gap)
                    alpha = peekAlpha()
                },
            )
        }
        if (peeks) swipe.next?.let { peek ->
            if (peek.url == null) {
                NewPagePill(
                    width = { if (floats()) 0f else (-barOffset() - gap).coerceAtLeast(0f) },
                    start = { barOffset() + barWidth + gap },
                )
            } else {
                PeekNavBar(
                    peek,
                    Modifier.graphicsLayer {
                        translationX = barOffset() + barWidth + gap
                        alpha = peekAlpha()
                    },
                )
            }
        }
        Box(
            Modifier.graphicsLayer {
                translationX = barOffset()
                alpha = if (swipes && floats()) 1f - progress() else 1f
            },
        ) { bar() }
    }
}

/** How far above the dock its swipes start in minimal mode. */
private val DockSwipeReach = 24.dp

/**
 * Lays the content out [reach] taller than it takes room for, the extra above:
 * a touch area that starts above the chrome it belongs to. The content must
 * pad its own top by [reach].
 */
private fun Modifier.reachingUp(reach: Dp): Modifier = layout { measurable, constraints ->
    val extra = reach.roundToPx()
    val maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + extra else Constraints.Infinity
    val placeable = measurable.measure(constraints.copy(maxHeight = maxHeight))
    layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) { placeable.place(0, -extra) }
}

/**
 * The touch target the page switch and the pull up to the pages are dragged
 * on: the upper row normally, the dock in minimal mode. A pull upwards is only
 * read where [allowsUp]. The chrome under the finger never moves itself.
 */
@Composable
internal fun SwipeTouchArea(
    swipe: PageSwipe,
    allowsUp: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** The area moves with the page, point for point under the finger. */
    movesWithPage: Boolean = false,
    content: @Composable () -> Unit,
) {
    val current by rememberUpdatedState(swipe)
    var width by remember { mutableIntStateOf(0) }
    // The bar moves and shrinks under the finger during a pull, so the pull is
    // measured in window coordinates.
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val gap = with(LocalDensity.current) { BarPeekGap.toPx() }
    // No other tabs to swipe or pull to there: a pull moves the sheet.
    val inLinkSheet = LocalLinkSheet.current != null
    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width }
            .onGloballyPositioned { coordinates[0] = it }
            .then(if (!enabled || inLinkSheet) Modifier else Modifier.pointerInput(allowsUp) {
                fun inWindow(position: Offset): Offset =
                    coordinates[0]?.takeIf { it.isAttached }?.localToRoot(position) ?: position
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = Offset.Zero
                    val first = awaitTouchSlopOrCancellation(down.id) { change, over ->
                        moved = over
                        change.consume()
                    } ?: return@awaitEachGesture
                    val kind = ChromeSwipe.classify(moved.x, moved.y, allowsUp)
                    if (kind == ChromeSwipe.Drag.None) return@awaitEachGesture
                    followSwipe(
                        kind, down.id, first, moved,
                        swipe = { current },
                        scale = { if (movesWithPage) 1f else current.span() / (width + gap).coerceAtLeast(1f) },
                        inWindow = ::inWindow,
                    )
                }
            }),
    ) {
        content()
    }
}

/**
 * Follows a drag on the chrome to its end, once it is clear which way it goes:
 * up pulls the page to the pages, sideways turns it. [scale] is how far the
 * page moves for each pixel of the finger.
 */
private suspend fun AwaitPointerEventScope.followSwipe(
    kind: ChromeSwipe.Drag,
    id: PointerId,
    first: PointerInputChange,
    moved: Offset,
    swipe: () -> PageSwipe,
    scale: () -> Float,
    inWindow: (Offset) -> Offset,
    pass: PointerEventPass = PointerEventPass.Main,
) {
    val velocity = VelocityTracker()
    if (kind == ChromeSwipe.Drag.Up) {
        val origin = inWindow(first.position)
        velocity.addPosition(first.uptimeMillis, origin)
        swipe().onPullStart()
        var last = Offset.Zero
        var ended = false
        try {
            while (true) {
                val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == id }
                if (change == null) {
                    ended = true
                    swipe().onPullEnd(PagePullEnd(last, 0f, cancelled = true))
                    break
                }
                if (!change.pressed) {
                    ended = true
                    // Compose reports a touch the system took as a lift that is
                    // consumed before anyone has seen it.
                    swipe().onPullEnd(
                        PagePullEnd(last, velocity.calculateVelocity().y, cancelled = change.isConsumed),
                    )
                    break
                }
                change.consume()
                val here = inWindow(change.position)
                // A busy frame delivers several moves as one. Without the ones
                // in between, a quick swipe would look like a resting finger.
                change.historical.forEach { velocity.addPosition(it.uptimeMillis, inWindow(it.position)) }
                velocity.addPosition(change.uptimeMillis, here)
                last = here - origin
                swipe().onPullChange(last)
            }
        } finally {
            // The bar left the screen under the finger (the
            // menu sheet's row, say): the page must not stay
            // where the pull left it.
            if (!ended) swipe().onPullEnd(PagePullEnd(last, 0f, cancelled = true))
        }
    } else {
        // In the window as well: the split picker's field moves with the page.
        var last = inWindow(first.position)
        velocity.addPosition(first.uptimeMillis, last)
        swipe().onStart()
        swipe().onDrag(moved.x * scale())
        var ended = false
        try {
            while (true) {
                val change = awaitPointerEvent(pass).changes.firstOrNull { it.id == id }
                if (change == null) {
                    ended = true
                    swipe().onCancel()
                    break
                }
                if (!change.pressed) {
                    ended = true
                    if (change.isConsumed) {
                        swipe().onCancel()
                    } else {
                        // The way since the last move counts too.
                        swipe().onDrag((inWindow(change.position).x - last.x) * scale())
                        swipe().onEnd(velocity.calculateVelocity().x)
                    }
                    break
                }
                val here = inWindow(change.position)
                val amount = here.x - last.x
                last = here
                change.consume()
                change.historical.forEach { velocity.addPosition(it.uptimeMillis, inWindow(it.position)) }
                velocity.addPosition(change.uptimeMillis, here)
                swipe().onDrag(amount * scale())
            }
        } finally {
            // The bar left the screen under the finger (the
            // menu sheet's row closing, say): the page goes back
            // instead of staying half turned.
            if (!ended) swipe().onCancel()
        }
    }
}

/**
 * The bar's swipes on the pill it shrinks into. The pill stays where it is, as
 * the dock does in minimal mode; only the page follows the finger.
 *
 * Keep it on the bar at all times and switch it with [active], read as the
 * finger comes down: a pull up ends the pill, and must not end the gesture.
 * It reads ahead of the pill's own tap, and a drag it takes is no tap.
 *
 * The pill reaches into the strip at the bottom where Android takes an upward
 * swipe for Home or Recents. A pull started there is left untouched, so the
 * system gets the whole gesture; only the part of the pill above the strip
 * still pulls the page into the overview.
 */
@Composable
private fun Modifier.pillSwipes(swipe: PageSwipe, active: Boolean): Modifier {
    val current by rememberUpdatedState(swipe)
    // The link sheet has no other tabs to swipe or pull to.
    val enabled by rememberUpdatedState(active && LocalLinkSheet.current == null)
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val systemBottom = with(LocalDensity.current) {
        WindowInsets.mandatorySystemGestures.getBottom(this).toFloat()
    }
    val windowHeight = LocalWindowInfo.current.containerSize.height.toFloat()
    val homeZoneTop by rememberUpdatedState(
        if (systemBottom > 0f && windowHeight > 0f) windowHeight - systemBottom else Float.POSITIVE_INFINITY,
    )
    return this
        .onGloballyPositioned { coordinates[0] = it }
        .pointerInput(Unit) {
            fun inWindow(position: Offset): Offset =
                coordinates[0]?.takeIf { it.isAttached }?.localToRoot(position) ?: position
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (!enabled) return@awaitEachGesture
                val origin = inWindow(down.position)
                val inHomeZone = origin.y >= homeZoneTop
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes
                        .firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    val moved = inWindow(change.position) - origin
                    val far = moved.getDistance() >= viewConfiguration.touchSlop
                    if (far) {
                        // An upward pull from the system's bottom strip belongs
                        // to Android (Home, Recents), never to the page overview.
                        if (inHomeZone &&
                            ChromeSwipe.classify(moved.x, moved.y, allowsUp = true) == ChromeSwipe.Drag.Up
                        ) {
                            return@awaitEachGesture
                        }
                        // Also when the way comes in one piece with the lift: no tap.
                        change.consume()
                    }
                    if (!change.pressed) return@awaitEachGesture
                    if (!far) continue
                    val kind = ChromeSwipe.classify(moved.x, moved.y, allowsUp = !inHomeZone)
                    if (kind == ChromeSwipe.Drag.None) return@awaitEachGesture
                    followSwipe(
                        kind, down.id, change, moved,
                        swipe = { current },
                        scale = { 1f },
                        inWindow = ::inWindow,
                        pass = PointerEventPass.Initial,
                    )
                    return@awaitEachGesture
                }
            }
        }
}

/**
 * Past the last page there is nothing to show an address for: a pill opens in
 * the space the bar leaves behind, as wide as the finger has pulled it.
 */
@Composable
private fun NewPagePill(width: () -> Float, start: () -> Float) {
    val zen = LocalZenColors.current
    val icon = with(LocalDensity.current) { 20.dp.toPx() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(BarHeight)
            .graphicsLayer { translationX = start() }
            .drawBehind {
                val radius = CornerRadius(20.dp.toPx())
                drawRoundRect(zen.chrome, size = Size(width(), size.height), cornerRadius = radius)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Icon(
            imageVector = Icons.Outlined.Add,
            contentDescription = null,
            tint = zen.ink.copy(alpha = 0.8f),
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer {
                    translationX = (width() - icon) / 2
                    alpha = (width() / (90.dp.toPx())).coerceIn(0f, 1f)
                },
        )
    }
}

/**
 * The whole bar of the page coming in, drawn by the same code as the real one:
 * when the swipe ends, the real bar takes over without a visible change.
 */
@Composable
private fun PeekNavBar(peek: PeekBar, modifier: Modifier) {
    val zen = LocalZenColors.current
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
        NavBar(
            canGoBack = peek.canGoBack,
            canGoForward = peek.canGoForward,
            effectiveUrl = peek.url.orEmpty(),
            title = peek.title,
            isLoading = false,
            progress = { 0f },
            onBack = {},
            onForward = {},
            onReload = {},
            onStop = {},
            onBeginAddressEdit = {},
            barColor = zen.chrome,
        )
    }
}

/** Space between two bars while they slide past each other. */
private val BarPeekGap = 12.dp

/** The page count in a rounded square, the way Safari shows open tabs. */
@Composable
internal fun PageCountBadge(count: Int, color: Color, small: Boolean = false) {
    val shape = RoundedCornerShape(if (small) 6.dp else 7.dp)
    val side = if (small) 20.dp else 23.dp
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = side, minHeight = side)
            .border(if (small) 1.75.dp else 2.dp, color, shape)
            .padding(horizontal = if (small) 3.dp else 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (count > 99) "99+" else count.toString(),
            style = if (small) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = color,
            maxLines = 1,
        )
    }
}

// MARK: - Navigation bar

@Composable
private fun NavBar(
    canGoBack: Boolean,
    canGoForward: Boolean,
    effectiveUrl: String,
    /** An error page is shown: no connection to vouch for. */
    pageFailed: Boolean = false,
    /** The document loaded under the reader's certificate exception: not secure. */
    certificateException: Boolean = false,
    title: String,
    isLoading: Boolean,
    /** Read by the fill alone, so a loading page does not compose the bar again. */
    progress: () -> Float,
    onBack: () -> Unit,
    onForward: () -> Unit,
    backHistory: NavHistory? = null,
    forwardHistory: NavHistory? = null,
    onReload: () -> Unit,
    onStop: () -> Unit,
    /** Long press on Reload: bypass the cache for this one load. */
    onHardReload: (() -> Unit)? = null,
    /** Long press on Reload: show the page once with blocking off, or null. */
    onReloadWithoutBlocking: (() -> Unit)? = null,
    /** Copy Link, left of the reload. Only while the page menu is open; null hides it. */
    onCopyLink: CopyLinkAction? = null,
    onBeginAddressEdit: () -> Unit,
    barColor: Color,
    modifier: Modifier = Modifier,
    /** 0 for the full bar, 1 for the pill (see `MiniBrowserBar`). Read while laying out. */
    mini: () -> Float = { 0f },
    minimized: Boolean = false,
    onExpand: () -> Unit = {},
    /** The swipes on the pill, kept to its own width. */
    pillSwipes: Modifier = Modifier,
    /** Standing in the open menu, on the sheet's own colour. */
    inMenu: Boolean = false,
) {
    val zen = LocalZenColors.current
    // The pill's width follows the domain, at the pill's text size.
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.titleMedium
    val domain = if (effectiveUrl.isNotEmpty()) addressDisplay(effectiveUrl) else ""
    val labelWidth = remember(domain, labelStyle) {
        measurer.measure(domain, labelStyle, softWrap = false, maxLines = 1).size.width
    }
    // The full bar is laid out at its own size under the pill and clipped to
    // it: the pane morphs between the two, the controls inside stay put.
    val full = remember { IntArray(2) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val p = mini()
                val fullW = constraints.maxWidth
                val fullH = BarHeight.roundToPx()
                full[0] = fullW
                full[1] = fullH
                val pillW = (labelWidth * MiniTextScale + 2 * MiniPillPadding.toPx())
                    .roundToInt()
                    .coerceIn(MiniPillHeight.roundToPx() * 2, fullW)
                val w = (fullW + (pillW - fullW) * p).roundToInt()
                val h = (fullH + (MiniPillHeight.roundToPx() - fullH) * p).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(fullW, h) { placeable.place((fullW - w) / 2, 0) }
            }
            .then(
                if (inMenu) {
                    Modifier.clip(DockShape).background(zenListSegmentColor())
                } else {
                    Modifier.pane(DockShape, barColor)
                },
            )
            .loadingFill(isLoading, progress)
            .then(pillSwipes),
    ) {
        Box(
            // Folded into the pill, the full row's actions are out of reach:
            // the pill is the one button, for touch and TalkBack alike.
            (if (minimized) Modifier.clearAndSetSemantics {} else Modifier)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(Constraints.fixed(full[0], full[1]))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        (constraints.maxWidth - full[0]) / 2,
                        (constraints.maxHeight - full[1]) / 2,
                    )
                }
            },
        ) {
        NavControls(
            canGoBack = canGoBack,
            canGoForward = canGoForward,
            effectiveUrl = effectiveUrl,
            pageFailed = pageFailed,
            certificateException = certificateException,
            title = title,
            isLoading = isLoading,
            onBack = onBack,
            onForward = onForward,
            backHistory = backHistory,
            forwardHistory = forwardHistory,
            onReload = onReload,
            onStop = onStop,
            onHardReload = onHardReload,
            onReloadWithoutBlocking = onReloadWithoutBlocking,
            onCopyLink = onCopyLink,
            onBeginAddressEdit = onBeginAddressEdit,
            mini = mini,
        )
        }
        // The pill is one button: a tap anywhere on it brings the bar back.
        if (minimized) {
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = "Show toolbar",
                        role = Role.Button,
                        onClick = onExpand,
                    )
                    .semantics { contentDescription = "Show toolbar" },
            )
        }
    }
}

/**
 * Loading fills the whole bar from its left edge, as on iOS: a line inside
 * would never sit right against the capsule's curve. However the load ends,
 * the fill first reaches the end of the bar and only then fades away.
 */
@Composable
private fun Modifier.loadingFill(isLoading: Boolean, progress: () -> Float): Modifier {
    val fillWidth = remember { Animatable(0f) }
    val fillAlpha = remember { Animatable(0f) }
    val fillTint = MaterialTheme.colorScheme.onSurface.copy(alpha = LoadingFillAlpha)
    val currentProgress by rememberUpdatedState(progress)
    LaunchedEffect(isLoading) {
        if (isLoading) {
            fillWidth.snapTo(0f)
            fillAlpha.snapTo(1f)
            snapshotFlow { currentProgress() }.collectLatest { next ->
                if (next > fillWidth.value) fillWidth.animateTo(next, tween(250))
            }
        } else if (fillAlpha.value > 0f) {
            fillWidth.animateTo(1f, tween(280))
            fillAlpha.animateTo(0f, tween(300))
            fillWidth.snapTo(0f)
        }
    }
    return drawBehind {
        val a = fillAlpha.value
        if (a > 0f) {
            // One piece that slides in from the left. At the end of a load the
            // front has left the bar.
            val front = LoadingFrontLength.toPx()
            val span = size.width + front
            val left = -span * (1f - fillWidth.value)
            drawRect(
                Brush.horizontalGradient(
                    *loadingFillStops(fillTint, size.width, front),
                    startX = left,
                    endX = left + span,
                ),
                alpha = a,
            )
        }
    }
}

/**
 * The same strength everywhere up to the front, as on iOS. The front falls
 * along an S-curve that starts and ends level: a straight ramp has a kink where
 * it begins, and the eye reads that as an edge of its own.
 */
private fun loadingFillStops(tint: Color, width: Float, front: Float): Array<Pair<Float, Color>> {
    val steps = 16
    return Array(steps + 2) { index ->
        if (index == 0) return@Array 0f to tint
        val t = (index - 1f) / steps
        val fall = t * t * t * (t * (t * 6f - 15f) + 10f)
        (width + front * t) / (width + front) to tint.copy(alpha = tint.alpha * (1f - fall))
    }
}

/** The pill: slimmer than iOS's, the domain at 13 of the bar's 16. */
private val MiniPillHeight = 28.dp
private val MiniPillPadding = 12.dp
/** The loading fill's tint: lighter than iOS's, whose glass swallows some of it. */
private const val LoadingFillAlpha = 0.1f
/** How long the loading fill's soft front is. */
private val LoadingFrontLength = 56.dp
/** From the middle of the system's gesture handle up to the pill. */
private val PillHandleGap = 6.dp
/** Between the pill and the system's own buttons. */
private val PillButtonGap = 5.dp
/** Under the pill where the system keeps nothing at the bottom edge. */
private val PillMinBottomGap = 8.dp
private const val MiniTextScale = 13f / 16f

/**
 * The upper row's controls on their own: back and forward where they lead,
 * the address target, the reload or stop, and the domain over them. Shared by
 * the bar and, in minimal mode, the menu, so both read the same.
 */
@Composable
private fun NavControls(
    canGoBack: Boolean,
    canGoForward: Boolean,
    effectiveUrl: String,
    pageFailed: Boolean,
    certificateException: Boolean,
    title: String,
    isLoading: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    backHistory: NavHistory?,
    forwardHistory: NavHistory?,
    onReload: () -> Unit,
    onStop: () -> Unit,
    onHardReload: (() -> Unit)? = null,
    onReloadWithoutBlocking: (() -> Unit)? = null,
    /** Copy Link, left of the reload. Only while the page menu is open; null hides it. */
    onCopyLink: CopyLinkAction? = null,
    onBeginAddressEdit: () -> Unit,
    modifier: Modifier = Modifier,
    /** Toward the pill: the glyphs fade, the domain shrinks. Read while drawing. */
    mini: () -> Float = { 0f },
) {
    val zen = LocalZenColors.current
    // Pressing the address answers as on iOS: the domain pales under the
    // finger. No ripple or hover plate: it could only fill the strip between
    // the glyphs, a box inside the bar's own shape.
    val addressPress = remember { MutableInteractionSource() }
    val addressPressed by addressPress.collectIsPressedAsState()
    val domainAlpha by animateFloatAsState(
        targetValue = if (addressPressed) PressedDomainAlpha else 1f,
        animationSpec = tween(if (addressPressed) 60 else 220),
        label = "domainPress",
    )
    // The row is at least the bar's own height, and taller when the domain's
    // line is: the label is the tallest thing in it, and at large text sizes it
    // must grow the bar rather than be drawn out of it.
    Box(modifier = modifier.fillMaxWidth().heightIn(min = BarHeight)) {
        // Back and forward only while they lead somewhere: most pages never
        // go forward, and the domain gets the room instead.
        Row(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = (1f - mini() * 2f).coerceIn(0f, 1f) }
                .padding(horizontal = BarPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = canGoBack,
                enter = androidx.compose.animation.fadeIn(tween(200)),
                exit = androidx.compose.animation.fadeOut(tween(200)),
            ) {
                NavGlyph(
                    icon = Icons.AutoMirrored.Outlined.ArrowBack,
                    description = stringResource(R.string.browser_back),
                    // Off while it fades out, so a tap then does not close the page.
                    enabled = canGoBack,
                    onClick = onBack,
                    history = backHistory,
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = canGoForward,
                enter = androidx.compose.animation.fadeIn(tween(200)),
                exit = androidx.compose.animation.fadeOut(tween(200)),
            ) {
                NavGlyph(
                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                    description = stringResource(R.string.browser_forward),
                    enabled = canGoForward,
                    onClick = onForward,
                    history = forwardHistory,
                )
            }

            // The tap target. What it says is drawn over the whole bar below.
            val connection = connectionDescription(effectiveUrl, pageFailed, certificateException)
            val name = when {
                title.isNotBlank() -> title
                effectiveUrl.isNotEmpty() -> addressDisplay(effectiveUrl)
                else -> stringResource(R.string.browser_search_placeholder)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(BarHeight - 8.dp)
                    .clickable(
                        interactionSource = addressPress,
                        indication = null,
                        role = Role.Button,
                        onClick = onBeginAddressEdit,
                    )
                    // TalkBack hears the page's own name and the connection,
                    // while the eye gets the domain.
                    .semantics { contentDescription = listOfNotNull(name, connection).joinToString(", ") },
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = onCopyLink != null,
                // Its slot grows and shrinks with the domain's inset below, so
                // a long domain never runs under the icon on the way.
                enter = androidx.compose.animation.expandHorizontally(tween(200)) +
                    androidx.compose.animation.fadeIn(tween(200)),
                exit = androidx.compose.animation.shrinkHorizontally(tween(200)) +
                    androidx.compose.animation.fadeOut(tween(200)),
            ) {
                CopyLinkGlyph(onCopyLink)
            }

            NavGlyph(
                icon = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                description = stringResource(
                    if (isLoading) R.string.browser_stop else R.string.browser_reload,
                ),
                enabled = true,
                onClick = if (isLoading) onStop else onReload,
                onLongClick = if (isLoading) null else onHardReload,
                onReloadWithoutBlocking = if (isLoading) null else onReloadWithoutBlocking,
            )
        }

        // Laid out on the whole bar from the buttons that show, not from the
        // address area's frame, so it moves in the same animation as they fade.
        val leading by androidx.compose.animation.core.animateDpAsState(
            targetValue = BarPadding + GlyphWidth * ((if (canGoBack) 1 else 0) + (if (canGoForward) 1 else 0)),
            animationSpec = tween(200),
            label = "domainLeading",
        )
        // The reload, and Copy Link while the menu is open; the menu lives in
        // the dock, and the address gets the rest.
        val trailing by androidx.compose.animation.core.animateDpAsState(
            targetValue = BarPadding + GlyphWidth * (if (onCopyLink != null) 2 else 1),
            animationSpec = tween(200),
            label = "domainTrailing",
        )
        DomainLabel(
            text = when {
                effectiveUrl.isNotEmpty() -> addressDisplay(effectiveUrl)
                else -> stringResource(R.string.browser_search_placeholder)
            },
            symbol = domainSymbol(effectiveUrl, pageFailed, certificateException),
            dimmed = effectiveUrl.isEmpty(),
            leadingInset = leading,
            trailingInset = trailing,
            // Not matchParentSize: the label decides the row's height, so a
            // large text size grows the bar instead of drawing the domain out
            // of its top and bottom.
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = BarHeight)
                .graphicsLayer {
                    val scale = 1f - (1f - MiniTextScale) * mini()
                    scaleX = scale
                    scaleY = scale
                    alpha = domainAlpha
                },
        )
    }
}

/** The domain under a finger on the address, as iOS dims it. */
private const val PressedDomainAlpha = 0.4f

/** The bar's side padding and the width of one glyph slot in it. */
private val BarPadding = 8.dp
private val GlyphWidth = 40.dp

/** How long the fade is where a domain runs out of room. */
private val DomainFade = 28.dp

/**
 * The domain, in the middle of the whole bar as in Safari, so back appearing
 * beside it does not push it around; only when the buttons leave too little
 * room does it slide aside. A domain too long for its space fades out at its
 * end instead of breaking off with "…".
 */
@Composable
private fun DomainLabel(
    text: String,
    symbol: ImageVector?,
    dimmed: Boolean,
    leadingInset: Dp,
    trailingInset: Dp,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    val density = LocalDensity.current
    val leadingPx = with(density) { leadingInset.toPx() }
    val trailingPx = with(density) { trailingInset.toPx() }
    val fadePx = with(density) { DomainFade.toPx() }
    var overflows by remember { mutableStateOf(false) }
    Layout(
        content = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (symbol != null) {
                    Icon(
                        imageVector = symbol,
                        contentDescription = null,
                        tint = zen.ink.copy(alpha = 0.6f),
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    color = zen.ink.copy(alpha = if (dimmed) 0.55f else 1f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        },
        modifier = modifier
            .clearAndSetSemantics {}
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                val end = size.width - trailingPx
                clipRect(left = leadingPx, right = end) { this@drawWithContent.drawContent() }
                if (overflows) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.Black),
                            startX = end - fadePx,
                            endX = end,
                        ),
                        topLeft = Offset(end - fadePx, 0f),
                        size = Size(fadePx, size.height),
                        blendMode = BlendMode.DstOut,
                    )
                }
            },
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(Constraints())
        val width = constraints.maxWidth
        // As tall as the text, never less than the bar: the modifier's minimum
        // height is what keeps the resting height at BarHeight.
        val height = maxOf(constraints.minHeight, placeable.height)
        val area = (width - leadingPx - trailingPx).coerceAtLeast(0f)
        val over = placeable.width > area + 0.5f
        if (over != overflows) overflows = over
        val x = if (over) {
            leadingPx
        } else {
            ((width - placeable.width) / 2f).coerceIn(leadingPx, (width - trailingPx - placeable.width).coerceAtLeast(leadingPx))
        }
        layout(width, height) {
            placeable.place(x.roundToInt(), (height - placeable.height) / 2)
        }
    }
}

/**
 * An open padlock for an unencrypted page, a warning for one that only loaded
 * past a certificate error, the magnifier for an empty one, nothing otherwise.
 */
private fun domainSymbol(
    effectiveUrl: String,
    pageFailed: Boolean,
    certificateException: Boolean,
): ImageVector? = when {
    effectiveUrl.isEmpty() -> Icons.Outlined.Search
    certificateException && effectiveUrl.startsWith("https://") && !pageFailed ->
        Icons.Outlined.WarningAmber
    effectiveUrl.startsWith("http://") && !pageFailed -> Icons.Outlined.LockOpen
    else -> null
}

/** What the connection is, for TalkBack. A search or an error page says nothing. */
@Composable
private fun connectionDescription(
    effectiveUrl: String,
    pageFailed: Boolean,
    certificateException: Boolean,
): String? = when {
    pageFailed -> null
    effectiveUrl.startsWith("https://") && certificateException ->
        stringResource(R.string.browser_connection_insecure)
    effectiveUrl.startsWith("https://") -> stringResource(R.string.browser_connection_secure)
    effectiveUrl.startsWith("http://") -> stringResource(R.string.browser_connection_insecure)
    else -> null
}

/**
 * Copy Link in the navigation row: [copy] puts the address on the clipboard,
 * [done] closes the menu once the button has shown that it did. [menuOpen] is
 * false while the menu, and the button with it, is on its way out.
 */
internal class CopyLinkAction(val menuOpen: Boolean, val copy: () -> Unit, val done: () -> Unit)

/** How long the check takes to stand, and how long it stays before the menu goes. */
private const val CopyMorphMs = 150
private const val CopyHoldMs = 100L

/**
 * The copy icon turns into a check, the phone taps as the check stands, and
 * only then the menu goes: closing at once would hide that anything happened.
 * Null while the glyph is on its way out.
 */
@Composable
private fun CopyLinkGlyph(action: CopyLinkAction?) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var copied by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(action)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf<Job?>(null) }
    // The button outlives the menu by its exit. A menu closed by hand meanwhile
    // is not closed again, and one reopened by then starts with the link.
    val menuOpen = action?.menuOpen == true
    LaunchedEffect(menuOpen) {
        if (menuOpen) copied = false else closing?.cancel()
    }
    IconButton(
        onClick = {
            if (!copied) {
                latest?.copy?.invoke()
                copied = true
                closing = scope.launch {
                    delay(CopyMorphMs.toLong())
                    Haptics.perform(context, Haptics.Kind.CONFIRM)
                    delay(CopyHoldMs)
                    latest?.done?.invoke()
                }
            }
        },
        shapes = IconButtonDefaults.shapes(shape = CircleShape),
        modifier = Modifier.size(GlyphWidth),
        enabled = action != null,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        androidx.compose.animation.AnimatedContent(
            targetState = copied,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(CopyMorphMs)) togetherWith fadeOut(tween(CopyMorphMs))
                } else {
                    (scaleIn(tween(CopyMorphMs), initialScale = 0.4f) + fadeIn(tween(CopyMorphMs)))
                        .togetherWith(scaleOut(tween(CopyMorphMs / 2), targetScale = 0.4f) + fadeOut(tween(CopyMorphMs / 2)))
                }
            },
            contentAlignment = Alignment.Center,
            label = "copyLink",
        ) { done ->
            Icon(
                imageVector = if (done) Icons.Outlined.Check else Icons.Outlined.Link,
                contentDescription = stringResource(R.string.browser_copy_link),
                modifier = Modifier.size(NavIcon),
            )
        }
    }
}

/**
 * Icon-only glyph for the navigation bar: no chrome of its own. The ripple is
 * the platform's own, clipped to the glyph's circle, so no rounded square is
 * drawn under the icon. A glyph with a long press also opens its menu under
 * itself; the long press gets the platform's haptic feedback.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavGlyph(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    /** The glyph's long-press action; null for a glyph without a menu. */
    onLongClick: (() -> Unit)? = null,
    /** The menu's second item, only where blocking is on for the site. */
    onReloadWithoutBlocking: (() -> Unit)? = null,
    /** Back and Forward: the pages a long press offers instead. */
    history: NavHistory? = null,
) {
    val contentColor = MaterialTheme.colorScheme.onSurface
    if (onLongClick == null && history == null) {
        IconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(shape = CircleShape),
            // The slot the domain's insets count with, not the 48 dp an icon
            // button takes by itself.
            modifier = Modifier.size(GlyphWidth),
            enabled = enabled,
            // The bar's ink, like the reload next to it: the inherited
            // content colour is black even on the dark bar.
            colors = IconButtonDefaults.iconButtonColors(contentColor = contentColor),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                modifier = Modifier.size(NavIcon),
            )
        }
    } else {
        // A long press needs `combinedClickable`, which a native icon button
        // does not expose: the same look with the native ripple clipped round.
        var menuOpen by remember { mutableStateOf(false) }
        val longPressLabel = stringResource(
            if (history != null) R.string.browser_history_menu else R.string.browser_reload,
        )
        val press = remember { MutableInteractionSource() }
        if (history != null) {
            // The engine reports its list a moment late. Asked as the finger
            // comes down, the answer is there before the menu is.
            val pressed by press.collectIsPressedAsState()
            LaunchedEffect(pressed) { if (pressed) history.onPress() }
        }
        val system = LocalViewConfiguration.current
        val hold = remember(system, history != null) {
            if (history == null) system else object : ViewConfiguration by system {
                override val longPressTimeoutMillis = HistoryPressMs
            }
        }
        Box {
            CompositionLocalProvider(LocalViewConfiguration provides hold) {
                Box(
                    modifier = Modifier
                        .size(GlyphWidth)
                        .clip(CircleShape)
                        .combinedClickable(
                            interactionSource = press,
                            indication = ripple(color = contentColor),
                            enabled = enabled,
                            role = Role.Button,
                            onClick = onClick,
                            onLongClick = { menuOpen = true },
                            onLongClickLabel = longPressLabel,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = description,
                        tint = if (enabled) contentColor else contentColor.copy(alpha = 0.38f),
                        modifier = Modifier.size(NavIcon),
                    )
                }
            }
            if (history != null) {
                HistoryMenu(history, expanded = menuOpen && enabled, onDismiss = { menuOpen = false })
                return@Box
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.browser_reload_hard)) },
                    leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onLongClick?.invoke()
                    },
                )
                if (onReloadWithoutBlocking != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.browser_reload_without_blocking)) },
                        leadingIcon = { Icon(Icons.Outlined.Shield, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onReloadWithoutBlocking()
                        },
                    )
                }
            }
        }
    }
}

/** The pages behind a long press on Back or Forward. */
internal class NavHistory(
    /** Read while the menu is open, so it follows the page. The nearest first. */
    val entries: () -> List<PageHistoryEntry>,
    /** A private page asks no site for its icon, and no icon stays behind. */
    val isPrivate: Boolean,
    /** The finger came down on the button. */
    val onPress: () -> Unit,
    val onPick: (PageHistoryEntry) -> Unit,
) {
    /** The same pages, with [first] done before one opens. */
    fun after(first: () -> Unit) = NavHistory(entries, isPrivate, onPress) { entry ->
        first()
        onPick(entry)
    }
}

/**
 * The menu stands above the bar, so the list runs upwards: the nearest page is
 * the lowest row, right over the finger, and a long list starts scrolled there.
 */
@Composable
private fun HistoryMenu(history: NavHistory, expanded: Boolean, onDismiss: () -> Unit) {
    // The menu fades out with the rows it had: the page moves on at once.
    var shown by remember { mutableStateOf(emptyList<PageHistoryEntry>()) }
    val current = if (expanded) history.entries() else shown
    SideEffect { shown = current }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    // Where the button is, in the window.
    var button by remember { mutableStateOf(IntOffset.Zero) }
    val width = with(density) {
        minOf(HistoryMenuMaxWidth, window.width.toDp() - HistoryMenuSide * 2).coerceAtLeast(0.dp)
    }
    val room = with(density) { button.y.toDp() } - HistoryMenuMargin
    // The anchor is as tall as the window: a short menu then never finds room
    // below it, over the bar or the dock. The button reaches past the drawn
    // bar, which is the air between the bar and the menu.
    Box(
        Modifier
            .onGloballyPositioned { button = it.positionInWindow().round() }
            .layout { measurable, _ ->
                val anchor = measurable.measure(Constraints.fixed(0, window.height.coerceAtLeast(0)))
                val lastStart = window.width - (width + HistoryMenuSide).roundToPx()
                layout(0, 0) { anchor.place(minOf(0, lastStart - button.x), 0) }
            },
    ) {
        Box(Modifier.fillMaxSize()) {
            DropdownMenu(
                expanded = expanded && current.isNotEmpty(),
                onDismissRequest = onDismiss,
                // A list longer than the room above the bar scrolls.
                modifier = Modifier.heightIn(max = room.coerceAtLeast(HistoryMenuMinHeight)),
                scrollState = remember(expanded) { ScrollState(Int.MAX_VALUE) },
            ) {
                current.asReversed().forEach { entry ->
                    HistoryRow(entry, history.isPrivate, Modifier.width(width)) {
                        onDismiss()
                        history.onPick(entry)
                    }
                }
            }
        }
    }
}

/** Tighter than Material's own menu item, so more of a title fits. */
@Composable
private fun HistoryRow(entry: PageHistoryEntry, isPrivate: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Beside the title rather than between the two lines.
        val iconModifier = if (entry.url.isEmpty()) Modifier else Modifier.offset(y = (-6).dp)
        Box(iconModifier) {
            // Only a private opener comes without an address.
            if (isPrivate || entry.url.isEmpty()) {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = null,
                    modifier = Modifier.size(HistoryIcon),
                )
            } else {
                Favicon(urlString = entry.url, size = HistoryIcon)
            }
        }
        Column {
            Text(
                entry.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.url.isNotEmpty()) {
                Text(
                    addressDisplay(entry.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Between the menu and the window's sides. */
private val HistoryMenuSide = 16.dp
private val HistoryMenuMaxWidth = 380.dp

/** What Material keeps clear between a menu and the window's top, and the menu's own padding. */
private val HistoryMenuMargin = 64.dp
private val HistoryMenuMinHeight = 96.dp

/** The hold that opens the history: shorter than the system's, which feels slow here. */
private const val HistoryPressMs = 260L

private val HistoryIcon = 18.dp

/** Room for "Keep tab" where the new page's plus is otherwise. */
private val KeepTabWidth = 120.dp

/** How long the bar takes to turn into the open menu's colours and back. */
private const val MenuCoverMs = 220

// MARK: - Dock

@Composable
private fun Dock(
    modifier: Modifier = Modifier,
    ink: Color,
    pageCount: Int,
    onOpenPages: () -> Unit,
    /** The spaces lie behind the browser: the middle opens a new page. */
    leavesToSpaces: Boolean = false,
    onNewPage: () -> Unit = {},
    onClose: () -> Unit,
    /** The page menu is open above the bar. */
    menuOpen: Boolean = false,
    onToggleMenu: () -> Unit = {},
) {
    // In the link sheet the page is no tab yet: the way out, "Keep tab" and
    // the page's menu.
    val linkSheet = LocalLinkSheet.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = DockInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val zen = LocalZenColors.current
        val context = LocalContext.current
        val pagesDescription = pluralStringResource(R.plurals.browser_page_count, pageCount, pageCount)
        if (linkSheet != null) {
            LeaveBrowserButton(ink = ink, side = PageDockSide, iconSize = PageDockIcon, onClick = linkSheet.onClose)
        } else {
            DockButton(
                icon = Icons.Outlined.Add,
                description = pagesDescription,
                tint = ink,
                width = PageDockSide,
                height = PageDockSide,
                onClick = onOpenPages,
                face = { color -> PageCountBadge(count = pageCount, color = color, small = true) },
            )
        }

        Spacer(Modifier.weight(1f))

        // A new page, on a page and over the overview alike: the dock reads
        // the same in both, so nothing trades places. Without the drawer there
        // is no way out elsewhere: the middle stays the way out.
        if (linkSheet != null) {
            val keepTab = stringResource(R.string.kept_keep_tab)
            DockButton(
                icon = Icons.Outlined.Add,
                description = keepTab,
                tint = ink,
                width = KeepTabWidth,
                height = PagePlusHeight,
                emphasized = true,
                onClick = linkSheet.onKeep,
                face = { color -> Text(keepTab, color = color, style = MaterialTheme.typography.titleSmall, maxLines = 1) },
            )
        } else if (leavesToSpaces) {
            DockButton(
                icon = Icons.Outlined.Add,
                description = stringResource(R.string.kept_new_page),
                tint = ink,
                width = PagePlusWidth,
                height = PagePlusHeight,
                iconSize = PageDockIcon,
                emphasized = true,
                onClick = {
                    Haptics.perform(context, Haptics.Kind.IMPACT)
                    onNewPage()
                },
            )
        } else {
            LeaveBrowserButton(ink = ink, side = PageDockSide, iconSize = PageDockIcon, onClick = onClose)
        }

        Spacer(Modifier.weight(1f))

        // The page's own menu, as iOS keeps it in the dock: the address bar
        // hands the ellipsis over so the address gets the room. A browser
        // without the spaces behind it still ends on its way out.
        if (leavesToSpaces || linkSheet != null) {
            // Open, it closes the menu: the ellipsis turns into a cross.
            DockButton(
                icon = if (menuOpen) Icons.Outlined.Close else Icons.Outlined.MoreVert,
                description = stringResource(
                    if (menuOpen) R.string.browser_close_menu else R.string.browser_more,
                ),
                tint = ink,
                width = PageDockSide,
                height = PageDockSide,
                onClick = onToggleMenu,
                face = { color ->
                    Crossfade(targetState = menuOpen, animationSpec = tween(MenuCoverMs), label = "menuGlyph") { open ->
                        Icon(
                            imageVector = if (open) Icons.Outlined.Close else Icons.Outlined.MoreVert,
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(PageDockIcon),
                        )
                    }
                },
            )
        } else {
            LeaveBrowserButton(ink = ink, side = PageDockSide, iconSize = PageDockIcon, onClick = onClose)
        }
    }
}

/** The way out of the browser, under the right thumb. */
@Composable
private fun LeaveBrowserButton(ink: Color, side: Dp = DockSide, iconSize: Dp = 24.dp, onClick: () -> Unit) {
    DockButton(
        icon = Icons.Outlined.Close,
        description = stringResource(R.string.browser_close),
        tint = ink,
        width = side,
        height = side,
        iconSize = iconSize,
        onClick = onClick,
    )
}

/**
 * The overview's controls, drawn exactly where the browser's dock has its own.
 * A long press on the archive closes everything. With the spaces behind the
 * browser the row ends on them, where a browser without one ends on its close.
 */
@Composable
internal fun OverviewDock(
    onNewPage: () -> Unit,
    onOpenHistory: () -> Unit,
    onArchiveLongPress: () -> Unit,
    onLeave: () -> Unit,
    /** The spaces lie behind the browser: the way out goes to them. */
    leavesToSpaces: Boolean = false,
    archiveMenu: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 0 the overview's own dock, 1 the page's: sizes and glyphs morph between
     * the two, so a card growing into its page carries one dock into the other.
     */
    morph: Float = 0f,
    /** False while the dock stands in for the page's, also where it only fades. */
    takesTaps: Boolean = morph <= 0f,
    /** False where the page's dock has the address in its middle: the plus fades on the way there. */
    plusStays: Boolean = true,
    pageCount: Int = 0,
) {
    val zen = LocalZenColors.current
    val navigationInset = dockNavigationInset()
    val p = morph.coerceIn(0f, 1f)
    // The page's buttons are its see-through pane over the bar's ground, and
    // that ground lies under this dock while it stands in: the fill turns
    // into the same pane as the shapes morph, so nothing switches when the
    // page's own dock takes over.
    // The page's pane is a translucent ink; blending towards it as it is would
    // drag the colour through grey while its alpha catches up. Its look over
    // the bar's ground is the opaque end of the blend.
    val pageFill = BarGlowLook.pane(zen.isDark).compositeOver(BarGlowLook.ground(zen.isDark))
    val fill = androidx.compose.ui.graphics.lerp(zen.chrome, pageFill, p)
    val side = lerp(DockSide, PageDockSide, p)
    val glyph = lerp(24.dp, PageDockIcon, p)

    val context = LocalContext.current

    /** A tap opens a new page. */
    val plus: @Composable () -> Unit = {
        DockButton(
            icon = Icons.Outlined.Add,
            description = stringResource(R.string.kept_new_page),
            tint = zen.ink,
            width = lerp(OverviewPlusWidth, PagePlusWidth, p),
            height = lerp(OverviewPlusHeight, PagePlusHeight, p),
            iconSize = glyph,
            container = fill,
            emphasized = true,
            modifier = if (plusStays) Modifier else Modifier.graphicsLayer { alpha = 1f - p },
            onClick = {
                Haptics.perform(context, Haptics.Kind.IMPACT)
                onNewPage()
            },
        )
    }

    // Morphing into the page's dock, the buttons look like the page's but
    // would still act as the overview's: while the dock stands in it takes
    // no taps and offers no actions.
    Box(modifier, contentAlignment = Alignment.BottomCenter) {
    Row(
        modifier = Modifier
            // The same column as the browser bar on a wide screen.
            .widthIn(max = ZenLayout.MaxContentWidth + 32.dp)
            .fillMaxWidth()
            .padding(
                start = 16.dp + DockInset,
                end = 16.dp + DockInset,
                bottom = barBottomGap(navigationInset) + RowGap,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A tap opens the archive, a long press closes everything.
        Box {
            DockButton(
                icon = Icons.Outlined.Inventory2,
                description = stringResource(R.string.archive_title),
                tint = zen.ink,
                width = side,
                height = side,
                container = fill,
                onClick = onOpenHistory,
                // With no pages there is nothing to close: no long press and
                // no TalkBack action.
                onLongClick = if (pageCount > 0) onArchiveLongPress else null,
                longPressStyle = true,
                // The same label the custom action carries: a long press is
                // invisible to TalkBack, so the action has to be listed.
                onLongClickLabel = stringResource(R.string.kept_close_all_label),
                face = { color ->
                    Box(contentAlignment = Alignment.Center) {
                        if (p < 1f) {
                            Icon(
                                Icons.Outlined.Inventory2,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(glyph).graphicsLayer { alpha = 1f - p },
                            )
                        }
                        if (p > 0f) {
                            Box(Modifier.graphicsLayer { alpha = p }) {
                                PageCountBadge(count = pageCount, color = color, small = true)
                            }
                        }
                    }
                },
            )
            archiveMenu()
        }
        Spacer(Modifier.weight(1f))
        if (leavesToSpaces) {
            // The spaces lie behind the browser: only three buttons, the plus
            // exactly centred between history and the laptop.
            plus()
            Spacer(Modifier.weight(1f))
            DockButton(
                icon = Icons.Outlined.Laptop,
                description = "Show spaces",
                tint = zen.ink,
                width = side,
                height = side,
                container = fill,
                onClick = onLeave,
                face = { color ->
                    Box(contentAlignment = Alignment.Center) {
                        if (p < 1f) {
                            Icon(
                                Icons.Outlined.Laptop,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(glyph).graphicsLayer { alpha = 1f - p },
                            )
                        }
                        if (p > 0f) {
                            Icon(
                                Icons.Outlined.MoreVert,
                                contentDescription = null,
                                tint = color,
                                modifier = Modifier.size(PageDockIcon).graphicsLayer { alpha = p },
                            )
                        }
                    }
                },
            )
        } else {
            DockButton(
                icon = Icons.Outlined.Close,
                description = stringResource(R.string.browser_close),
                tint = zen.ink,
                width = CloseWidth,
                height = CloseHeight,
                onClick = onLeave,
            )
            Spacer(Modifier.weight(1f))
            plus()
            Spacer(Modifier.weight(1f))
            LeaveBrowserButton(ink = zen.ink, onClick = onLeave)
        }
    }
    if (!takesTaps) {
        Box(
            Modifier
                .matchParentSize()
                .clearAndSetSemantics {}
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                .changes.forEach { it.consume() }
                        }
                    }
                },
        )
    }
    }
}

/**
 * The feature this debug build is for, from `test-label.xcconfig`. Across from
 * the overview's Settings button and centred on it.
 */
@Composable
internal fun TestLabelPill(label: String, modifier: Modifier = Modifier) {
    val zen = LocalZenColors.current
    Box(modifier.height(DockSide), contentAlignment = Alignment.CenterStart) {
        Text(
            text = label,
            color = zen.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(CircleShape)
                .background(zen.chrome)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

/**
 * One dock action as a Material 3 Expressive tonal icon button on the neutral
 * grey fill (`emphasized` is kept for its call sites and changes nothing). Round
 * at rest; the shape morphs on press. A long press falls back to a tonal
 * surface with the same shape, since the icon buttons expose no long click.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DockButton(
    icon: ImageVector,
    description: String,
    @Suppress("UNUSED_PARAMETER") tint: Color,
    width: Dp = DockSide,
    height: Dp = DockSide,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    emphasized: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Drawn instead of [icon] (the page count), in the content colour. [description] still names the button. */
    face: (@Composable (Color) -> Unit)? = null,
    iconSize: Dp = 24.dp,
    /** A fill of its own instead of the chrome's (the overview's dock morphing). */
    container: Color? = null,
    /**
     * The press look of a button with a long press, also while that long
     * press is off for now: the look does not switch as it comes and goes.
     */
    longPressStyle: Boolean = onLongClick != null,
) {
    val glow = LocalBarGlow.current
    // An icon brings its name along, a face does not.
    val name = if (face != null) Modifier.semantics { contentDescription = description } else Modifier
    if (!longPressStyle && glow == null) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = modifier.size(width, height).then(name),
            shapes = IconButtonDefaults.shapes(),
            colors = if (container != null) {
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = container,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                dockButtonColors()
            },
        ) {
            if (face != null) face(LocalContentColor.current) else Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(iconSize))
        }
    } else {
        val scheme = MaterialTheme.colorScheme
        val fill = container ?: LocalZenColors.current.chrome
        val content = scheme.onSurface
        val source = remember { MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        // The Expressive press: the round shape squares off while held.
        val corner by animateDpAsState(
            targetValue = if (pressed) 16.dp else height / 2,
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
            label = "dockPressCorner",
        )
        val shape = RoundedCornerShape(corner)
        Box(
            modifier = modifier
                .size(width, height)
                .then(name)
                .then(
                    if (glow != null) {
                        Modifier.barPane({ RoundedCornerShape(corner) }, LocalZenColors.current.isDark)
                    } else {
                        Modifier.clip(shape).background(fill, shape)
                    },
                )
                .combinedClickable(
                    interactionSource = source,
                    indication = ripple(color = content),
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                )
                // TalkBack only finds a long press by holding the finger
                // down. The same action as its own entry makes it reachable
                // from the actions list as well.
                .then(
                    if (onLongClickLabel != null && onLongClick != null) {
                        Modifier.semantics {
                            customActions = listOf(
                                CustomAccessibilityAction(onLongClickLabel) {
                                    onLongClick()
                                    true
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (face != null) face(content) else Icon(imageVector = icon, contentDescription = description, tint = content, modifier = Modifier.size(iconSize))
        }
    }
}

/** The dock's milky chrome fill, opaque: it floats over the live page. */
@Composable
private fun dockButtonColors() = IconButtonDefaults.filledTonalIconButtonColors(
    containerColor = LocalZenColors.current.chrome,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

// MARK: - Suggestions

/**
 * The address list on the sheet the bar sits on: only the rows, in the app's
 * own row metrics.
 *
 * One list, keyed by each row's rank: the model puts the pages from the
 * history first and appends the engine's phrases, and each keystroke only
 * rewrites the text in rows already on screen.
 *
 * The best match is the row next to the bar, nearest to the thumb: the list
 * runs upwards from a bar below it, and downwards from a split's bar at the
 * top of the screen.
 */
@Composable
private fun SuggestionPanel(
    rows: List<AddressSuggestion>,
    barBelow: Boolean,
    sheetColor: Color,
    motionMs: Int,
    onSelectVisit: (BrowserVisit) -> Unit,
    onSelect: (String) -> Unit,
    onSelectTyped: (String) -> Unit,
    onStopSuggesting: (BrowserVisit) -> Unit,
    onComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The list can outgrow the space over the keyboard, so it scrolls inside
    // the sheet instead of pushing the bar off the screen. The sheet's own
    // height follows the row count instead of jumping when an answer brings a
    // longer list. It starts, and stays, at the end with the best match.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = tween(motionMs),
                alignment = if (barBelow) Alignment.BottomStart else Alignment.TopStart,
            )
            .verticalScroll(rememberScrollState(), reverseScrolling = barBelow)
            .padding(top = 4.dp, bottom = 4.dp),
    ) {
        for (rank in if (barBelow) rows.indices.reversed() else rows.indices) {
            val row = rows[rank]
            // Keyed by rank, not by text: a new letter rewrites the rows
            // where they stand instead of one list fading out and another in.
            // Only a row the list did not have before fades in.
            key(rank) {
                SuggestionRowFade(tween(motionMs)) {
                    val content = @Composable {
                        SuggestionRow(
                            row = row,
                            onSelectVisit = onSelectVisit,
                            onSelect = onSelect,
                            onSelectTyped = onSelectTyped,
                            onComplete = onComplete,
                        )
                    }
                    val visit = row.visit
                    if (visit == null) {
                        content()
                    } else {
                        // The swipe belongs to the page, not to the place: the
                        // next page to stand here starts unswiped.
                        key(visit.url) {
                            ZenSwipeToDelete(
                                deleteLabel = stringResource(R.string.browser_dont_suggest),
                                onDelete = { onStopSuggesting(visit) },
                                icon = Icons.Outlined.VisibilityOff,
                                destructive = false,
                                rowColor = sheetColor,
                            ) { content() }
                        }
                    }
                }
            }
        }
    }
}

/** A row fades in on its own, so a longer answer does not pop a row in whole. */
@Composable
private fun SuggestionRowFade(motion: FiniteAnimationSpec<Float>, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    AnimatedVisibility(visible = shown, enter = fadeIn(animationSpec = motion)) {
        content()
    }
}

/**
 * One Material list item per row: a page prints only its name, a search its
 * phrase. The arrow on the right puts the row into the field without opening
 * it, as in most browsers.
 */
@Composable
private fun SuggestionRow(
    row: AddressSuggestion,
    onSelectVisit: (BrowserVisit) -> Unit,
    onSelect: (String) -> Unit,
    onSelectTyped: (String) -> Unit,
    onComplete: (String) -> Unit,
) {
    val visit = row.visit
    ZenListItem(
        headline = when (row.typed) {
            // An address is named by its host.
            AddressSuggestion.TypedAction.GO_TO -> stringResource(
                R.string.browser_go_to,
                runCatching { java.net.URI(row.text).host }.getOrNull() ?: row.text,
            )
            AddressSuggestion.TypedAction.SEARCH -> stringResource(R.string.browser_search_for, row.text)
            null -> row.text
        },
        singleLine = true,
        onClick = {
            when {
                visit != null -> onSelectVisit(visit)
                row.typed != null -> onSelectTyped(row.text)
                else -> onSelect(row.text)
            }
        },
        leadingContent = {
            if (visit != null) {
                Favicon(urlString = visit.url, size = 22.dp)
            } else if (row.typed == AddressSuggestion.TypedAction.GO_TO) {
                Icon(imageVector = Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null)
            } else {
                Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
            }
        },
        trailingContent = {
            IconButton(
                onClick = { onComplete(visit?.displayAddress ?: row.text) },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowOutward,
                    contentDescription = stringResource(R.string.browser_complete_suggestion),
                )
            }
        },
    )
}

// MARK: - Composer

/**
 * Whether the composer writes the screen's [screen] value into its state-based
 * field. The field owns the text while the user types: the screen's echo of
 * [synced] (the value both sides last agreed on) is skipped, so it can never
 * revert characters typed in the meantime or move the cursor. Only a real
 * programmatic change (opening the composer with the current URL, completing a
 * suggestion, clearing) differs and is applied. During an active composition
 * the echo is still skipped; a real programmatic change replaces the field and
 * ends the composition. An echo of an older value the field published
 * ([recentlyPublished]) is skipped too: it can arrive after the user typed on.
 */
internal fun addressShouldApplyToField(
    screen: TextFieldValue,
    fieldText: String,
    fieldSelection: TextRange,
    synced: TextFieldValue?,
    recentlyPublished: Collection<TextFieldValue> = emptyList(),
): Boolean {
    fun TextFieldValue.matches(other: TextFieldValue) = text == other.text && selection == other.selection
    if (screen.text == fieldText && screen.selection == fieldSelection) return false
    if (synced != null && screen.matches(synced)) return false
    if (recentlyPublished.any { screen.matches(it) }) return false
    return true
}

@Composable
private fun ComposerBar(
    addressText: TextFieldValue,
    onAddressTextChange: (TextFieldValue) -> Unit,
    focusRequester: FocusRequester,
    onAddressFocusedChange: (Boolean) -> Unit,
    onSubmitAddress: (String) -> Unit,
    onCancel: () -> Unit,
    barColor: Color,
    isPrivate: Boolean?,
    onTogglePrivate: () -> Unit,
    onImageSearch: ((ImageSearchSource) -> Unit)? = null,
) {
    val zen = LocalZenColors.current
    // The composer is composed by the address state, so its field reports
    // `false` once before the screen's focus request lands. Only a loss after a
    // real gain ends the edit: tapping the page takes the keyboard away, and
    // the bar must close the editor the way Cancel does instead of staying an
    // editor without a keyboard.
    var hadFocus by remember { mutableStateOf(false) }
    // The state-based field scrolls when a selection is dragged to its edge;
    // the screen still holds a `TextFieldValue`, so the two are kept equal.
    // The field is the source of truth while the user types: the screen value
    // is written back only when it changed for another reason (opening the
    // composer, completing a suggestion, clearing), never as an echo of what
    // the field just sent, so a fast typist cannot lose characters to a stale
    // round trip.
    val fieldState = rememberTextFieldState(addressText.text, addressText.selection)
    val latestOnChange by rememberUpdatedState(onAddressTextChange)
    // The value both sides last agreed on: the field's last report to the
    // screen, or a programmatic screen value that was just applied to the
    // field. It starts at the initial value the field was seeded with.
    var synced by remember { mutableStateOf(addressText) }
    // The last few values the field sent: a recomposition can launch the
    // effect below with one of them after the user has already typed on.
    val published = remember { ArrayDeque<TextFieldValue>() }
    LaunchedEffect(addressText) {
        val incoming = addressText
        if (!addressShouldApplyToField(
                screen = incoming,
                fieldText = fieldState.text.toString(),
                fieldSelection = fieldState.selection,
                synced = synced,
                recentlyPublished = published,
            )
        ) {
            return@LaunchedEffect
        }
        fieldState.edit {
            if (toString() != incoming.text) replace(0, length, incoming.text)
            selection = incoming.selection.coerceIn(0, length)
        }
        synced = incoming
    }
    // The field's text now and just before its last change: a Cut takes the
    // text out of the field before its copy reaches the clipboard.
    val recentText = remember { RecentFieldText() }
    LaunchedEffect(fieldState) {
        snapshotFlow {
            TextFieldValue(
                text = fieldState.text.toString(),
                selection = fieldState.selection,
                composition = fieldState.composition,
            )
        }.collect { value ->
            recentText.update(value.text)
            if (value != synced) {
                synced = value
                published.addLast(value)
                if (published.size > 16) published.removeFirst()
                latestOnChange(value)
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pane(ComposerShape, barColor, onGlass = true)
            .padding(horizontal = 6.dp)
            .heightIn(min = ComposerHeight),
        // One line sits in the middle; with more, the buttons stay at the
        // bottom, level with the last line (see [ComposerButtonInset]).
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: leave the field. Android browsers put the way back here, and
        // keep the trailing side for clearing the text.
        IconButton(
            onClick = onCancel,
            shapes = IconButtonDefaults.shapes(shape = CircleShape),
            modifier = Modifier
                .align(Alignment.Bottom)
                .padding(bottom = ComposerButtonInset)
                .size(ComposerButtonSize),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = zen.ink.copy(alpha = 0.8f),
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.common_cancel),
                modifier = Modifier.size(18.dp),
            )
        }
        // The glue drawn into an address is not part of it: what is copied or
        // cut is the address as typed. Compose copies the text it draws, and
        // takes no stand-in clipboard, so a copy that carries the glue is put
        // back without it while the field is open.
        val context = LocalContext.current
        DisposableEffect(context) {
            val manager = context.getSystemService(ClipboardManager::class.java)
            val listener = ClipboardManager.OnPrimaryClipChangedListener {
                val clip = manager?.primaryClip ?: return@OnPrimaryClipChangedListener
                val text = clip.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text
                if (text == null || !text.contains(WrapPoint)) return@OnPrimaryClipChangedListener
                // Only a copy out of this field: the text without the glue is
                // part of what the field holds. Anything else is left alone.
                val clean = withoutWrapPoints(text)
                if (!recentText.holds(clean, fieldState.text.toString())) {
                    return@OnPrimaryClipChangedListener
                }
                val label = clip.description?.label ?: ""
                manager.setPrimaryClip(ClipData.newPlainText(label, clean))
            }
            manager?.addPrimaryClipChangedListener(listener)
            onDispose { manager?.removePrimaryClipChangedListener(listener) }
        }
        BasicTextField(
            state = fieldState,
            // A long address wraps onto more lines, so all of it can be read.
            // It is still one line of text: Enter is Go, and line breaks that
            // come in with pasted or dictated text become spaces.
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1, maxHeightInLines = ComposerMaxLines),
            inputTransformation = AddressLineTransformation,
            outputTransformation = AddressWrapTransformation,
            // Lines are filled one after the other, never balanced, and a long
            // run is never split with a hyphen.
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = zen.ink,
                lineBreak = LineBreak.Simple,
                hyphens = Hyphens.None,
            ),
            cursorBrush = SolidColor(zen.ink),
            keyboardOptions = KeyboardOptions(
                imeAction = ImeAction.Go,
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
            ),
            onKeyboardAction = { onSubmitAddress(fieldState.text.toString()) },
            modifier = Modifier
                .weight(1f)
                .padding(vertical = ComposerTextPadding)
                .focusRequester(focusRequester)
                // Enter on a hardware keyboard means the same Go a soft
                // keyboard sends. It arrives as a key, so it is answered here
                // before the field sees it: an Enter the field takes as the
                // end of the edit closes the composer with the address still
                // unopened. The press counts, never the release.
                .onPreviewKeyEvent { event ->
                    val submit = submitOnEnter(event.key, event.type == KeyEventType.KeyDown)
                    if (submit) onSubmitAddress(fieldState.text.toString())
                    submit
                }
                // Only a focus *gain* is reported: the composer is composed by
                // the address state, so its first attach reports `false` and
                // would close the field again on the same frame. Closing is
                // explicit (Cancel, submit, back).
                .onFocusChanged { focus ->
                    if (focus.isFocused) {
                        hadFocus = true
                        onAddressFocusedChange(true)
                    } else if (hadFocus) {
                        // Losing the focus ends the edit; a submit that clears
                        // the focus itself has loaded the address already.
                        onAddressFocusedChange(false)
                    }
                },
            decorator = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (fieldState.text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.browser_search_placeholder),
                            style = MaterialTheme.typography.bodyLarge,
                            color = zen.ink.copy(alpha = 0.5f),
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (fieldState.text.isNotEmpty()) {
            IconButton(
                onClick = {
                    fieldState.edit {
                        replace(0, length, "")
                        selection = TextRange.Zero
                    }
                },
                shapes = IconButtonDefaults.shapes(shape = CircleShape),
                modifier = Modifier
                    .align(Alignment.Bottom)
                    .padding(bottom = ComposerButtonInset)
                    .size(ComposerButtonSize),
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = zen.ink.copy(alpha = 0.55f),
                ),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Cancel,
                    contentDescription = stringResource(R.string.browser_clear_search),
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            if (onImageSearch != null) ImageSearchButton(onImageSearch)
            if (isPrivate != null) {
                // Nothing typed into a new page yet: the clear button's slot
                // chooses whether the page opens private.
                PrivateToggle(isPrivate = isPrivate, onToggle = onTogglePrivate)
            }
        }
    }
}

/**
 * The address is one line of text even when it wraps: line breaks that arrive
 * with pasted or dictated text become spaces, the way a single-line field
 * takes them. Enter itself never gets here; it is Go.
 */
internal val AddressLineTransformation = InputTransformation {
    // One space for each break character, so the text keeps its length and
    // the caret and selection stay where they are.
    for (index in 0 until length) {
        val char = charAt(index)
        if (char == '\n' || char == '\r') replace(index, index + 1, " ")
    }
}

/** Glue that takes no space: no line may break where it stands. */
private const val WrapPoint = '\u2060'

/**
 * How the address wraps on screen. A line may only end at a space: everything
 * between two spaces (a URL, a long run of letters) runs to the end of the
 * line and goes on with the next character, instead of breaking early at its
 * slashes, dashes and question marks and leaving the line short. A run longer
 * than a line then breaks at the line's last character. Only the drawing
 * changes: the field's text stays the address as typed.
 */
internal val AddressWrapTransformation = OutputTransformation {
    // Every glue is its own tracked change, and tracking them costs more the
    // more there are: a text far past any address keeps the usual breaks.
    if (length > MaxGluedLength) return@OutputTransformation
    for (index in wrapGluePositions(toString()).asReversed()) {
        insert(index, WrapPoint.toString())
    }
}

/** Past this many characters the field wraps the usual way. */
private const val MaxGluedLength = 2_000

/**
 * Where the glue goes: between two whole characters (never inside an emoji
 * or a letter with its accent) when neither is a space.
 */
internal fun wrapGluePositions(text: String): List<Int> {
    val positions = mutableListOf<Int>()
    val characters = BreakIterator.getCharacterInstance()
    characters.setText(text)
    var boundary = characters.next()
    while (boundary != BreakIterator.DONE && boundary < text.length) {
        if (!text[boundary - 1].isWhitespace() && !text[boundary].isWhitespace()) {
            positions.add(boundary)
        }
        boundary = characters.next()
    }
    return positions
}

/** The field's text now and before its last change, for the copy cleanup. */
internal class RecentFieldText {
    private var current = ""
    private var previous = ""

    fun update(text: String) {
        if (text == current) return
        previous = current
        current = text
    }

    /** Whether [clean] is part of what the field holds or just held. */
    fun holds(clean: String, now: String): Boolean {
        if (clean.isEmpty()) return false
        return listOf(now, current, previous).any { !it.contains(WrapPoint) && it.contains(clean) }
    }
}

/** Drops the wrap points from what the field copies or cuts. */
internal fun withoutWrapPoints(text: CharSequence): String = text.toString().replace(WrapPoint.toString(), "")


/**
 * A picture in place of words. Only in the empty field: the first letter
 * gives the room back to the text.
 */
@Composable
private fun ImageSearchButton(onPick: (ImageSearchSource) -> Unit) {
    val zen = LocalZenColors.current
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            shapes = IconButtonDefaults.shapes(shape = CircleShape),
            modifier = Modifier.size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = Color.Transparent,
                contentColor = zen.ink.copy(alpha = 0.45f),
            ),
        ) {
            Icon(
                imageVector = Icons.Outlined.ImageSearch,
                contentDescription = stringResource(R.string.browser_image_search),
                modifier = Modifier.size(20.dp),
            )
        }
        // Asked as the menu opens: what the clipboard holds changes.
        val sources = remember(open) {
            buildList {
                add(Triple(ImageSearchSource.LIBRARY, R.string.browser_image_search_library, Icons.Outlined.PhotoLibrary))
                if (ImageSearchPictures.hasCamera(context)) {
                    add(Triple(ImageSearchSource.CAMERA, R.string.browser_image_search_camera, Icons.Outlined.PhotoCamera))
                }
                if (ImageSearchPictures.clipboardHasImage(context)) {
                    add(Triple(ImageSearchSource.CLIPBOARD, R.string.browser_image_search_paste, Icons.Outlined.ContentPaste))
                }
            }
        }
        // The keyboard stays: its leaving would end the edit.
        ZenMenu(expanded = open, onDismissRequest = { open = false }, takesFocus = false) {
            ZenMenuGroup(index = 0, count = 1) {
                sources.forEachIndexed { index, (source, label, icon) ->
                    ZenMenuItem(
                        text = { Text(stringResource(label)) },
                        onClick = {
                            open = false
                            onPick(source)
                        },
                        index = index,
                        count = sources.size,
                        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    )
                }
            }
        }
    }
}

/**
 * Open eyes for a normal page; lowered lids once it is private. The field is
 * short, so no label: the private page says so behind it.
 */
@Composable
private fun PrivateToggle(isPrivate: Boolean, onToggle: () -> Unit) {
    val zen = LocalZenColors.current
    val label = stringResource(R.string.browser_incognito)
    val hint = stringResource(R.string.browser_incognito_hint)
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .toggleable(value = isPrivate, role = Role.Switch, onValueChange = { onToggle() })
            .semantics { contentDescription = "$label. $hint" }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = if (isPrivate) painterResource(R.drawable.ic_incognito) else rememberVectorPainter(EyesIcons.Open),
            contentDescription = null,
            tint = zen.ink.copy(alpha = if (isPrivate) 0.8f else 0.45f),
            modifier = Modifier.size(20.dp),
        )
    }
}

// Keep the dock above the menu and suggestions when attached to the top edge.
private object TopSplitArrangement : Arrangement.Vertical {
    override fun androidx.compose.ui.unit.Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        var y = 0
        for (index in sizes.indices.reversed()) {
            outPositions[index] = y
            y += sizes[index]
        }
    }
}

// The menu is the first child. Keep it at the screen bottom while the dock stays at the top.
private object TopSplitMenuArrangement : Arrangement.Vertical {
    override fun androidx.compose.ui.unit.Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        with(TopSplitArrangement) { arrange(totalSize, sizes, outPositions) }
        if (sizes.size > 1) outPositions[0] = totalSize - sizes[0]
    }
}
