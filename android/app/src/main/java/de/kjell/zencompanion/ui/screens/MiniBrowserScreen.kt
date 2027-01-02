package de.kjell.zencompanion.ui.screens

import de.kjell.zencompanion.data.ClosedEntry
import de.kjell.zencompanion.data.ClosedPage
import de.kjell.zencompanion.data.closedEntries
import de.kjell.zencompanion.ui.browser.BrowserCommand
import de.kjell.zencompanion.ui.browser.KeyPress
import de.kjell.zencompanion.ui.browser.stepsRight
import kotlinx.coroutines.withTimeoutOrNull
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.FilledTonalIconButton
import de.kjell.zencompanion.BuildConfig
import de.kjell.zencompanion.ui.LocalDesktopBrowser
import de.kjell.zencompanion.ui.browser.rememberImageSearchPicker
import de.kjell.zencompanion.ui.browser.BrowserPageView
import de.kjell.zencompanion.ui.browser.onWhite
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.engine.Extensions
import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.ui.browser.ImageSearchOutcome
import de.kjell.zencompanion.ui.browser.ImageSearchSource
import de.kjell.zencompanion.data.ImageSearchEngine
import de.kjell.zencompanion.data.ImageSearch
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.SearchEngines
import de.kjell.zencompanion.data.SearchEssential
import de.kjell.zencompanion.data.SearchEssentialsStore
import de.kjell.zencompanion.data.SearchSuggestions
import de.kjell.zencompanion.ui.browser.PictureInPicture
import de.kjell.zencompanion.ui.browser.PeekOrigin
import androidx.compose.foundation.clickable
import de.kjell.zencompanion.ui.browser.fragmentActivity
import de.kjell.zencompanion.ui.browser.PrivateTabLock
import de.kjell.zencompanion.ui.browser.AppLoadClock
import de.kjell.zencompanion.ui.browser.BookmarkStore
import de.kjell.zencompanion.ui.browser.BrowserActionNotice
import de.kjell.zencompanion.ui.theme.BackgroundDark
import de.kjell.zencompanion.ui.theme.PrivatePageDark
import de.kjell.zencompanion.ui.theme.PrivateInk
import de.kjell.zencompanion.ui.theme.ZenLayout
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.fragment.app.FragmentActivity
import android.view.WindowManager
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import de.kjell.zencompanion.R
import de.kjell.zencompanion.util.FriendlyError
import de.kjell.zencompanion.sync.DesktopSync
import de.kjell.zencompanion.sync.BookmarksReadOnlyException
import de.kjell.zencompanion.sync.BookmarksSyncService
import de.kjell.zencompanion.sync.BookmarkNode
import de.kjell.zencompanion.sync.FailedSaves
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.sync.SendTabProvider
import de.kjell.zencompanion.ui.BrowserRepository
import de.kjell.zencompanion.ui.browser.BrowserDownload
import de.kjell.zencompanion.ui.browser.AddressEditClose
import de.kjell.zencompanion.ui.browser.AddressEditExit
import de.kjell.zencompanion.ui.browser.submitOnEnter
import de.kjell.zencompanion.ui.browser.BrowserDownloadCentre
import de.kjell.zencompanion.ui.browser.BarGlow
import de.kjell.zencompanion.ui.browser.BarGlowSampler
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.LocalBarGlow
import de.kjell.zencompanion.ui.browser.barGround
import android.view.ViewTreeObserver
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import de.kjell.zencompanion.ui.browser.DownloadFailure
import de.kjell.zencompanion.ui.browser.DownloadState
import de.kjell.zencompanion.ui.browser.DownloadSummary
import de.kjell.zencompanion.ui.browser.DownloadTask
import de.kjell.zencompanion.ui.browser.MiniBrowserViewModel
import de.kjell.zencompanion.ui.browser.PageHistoryEntry
import de.kjell.zencompanion.ui.browser.PageSession
import de.kjell.zencompanion.ui.browser.entriesAhead
import de.kjell.zencompanion.ui.browser.entriesBehind
import de.kjell.zencompanion.ui.browser.downloadPercent
import de.kjell.zencompanion.ui.browser.downloadReferrer
import de.kjell.zencompanion.ui.browser.downloadSummary
import de.kjell.zencompanion.data.ClosedPages
import de.kjell.zencompanion.ui.browser.translation.PageTranslationState
import de.kjell.zencompanion.ui.browser.translation.PageTranslationTrigger
import de.kjell.zencompanion.ui.browser.translation.SiteRuleAction
import de.kjell.zencompanion.ui.browser.LocalLinkSheet
import de.kjell.zencompanion.ui.browser.translation.showTranslationFailure
import de.kjell.zencompanion.ui.browser.translation.siteRuleAction
import de.kjell.zencompanion.ui.browser.translation.translationLanguageName
import de.kjell.zencompanion.data.BlockCategory
import de.kjell.zencompanion.data.BookmarkDestination
import de.kjell.zencompanion.data.BookmarksSaving
import de.kjell.zencompanion.data.BookmarksSource
import de.kjell.zencompanion.data.ContentBlocking
import de.kjell.zencompanion.data.ContentBlockingSettings
import de.kjell.zencompanion.data.ForceDarkSchedule
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.RaisedBarPlace
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.SplitPane
import de.kjell.zencompanion.data.TabLayout
import de.kjell.zencompanion.data.TranslationSettings
import de.kjell.zencompanion.data.siteTranslationKey
import de.kjell.zencompanion.ui.components.PinDestinationPicker
import de.kjell.zencompanion.ui.components.SaveKindMenuButton
import de.kjell.zencompanion.ui.components.nonBrowserApp
import de.kjell.zencompanion.ui.components.openURLExternally
import de.kjell.zencompanion.ui.components.openURLInApp
import de.kjell.zencompanion.ui.motion.DragValue
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.motion.springStiffness
import de.kjell.zencompanion.ui.sendtab.SendToDeviceMenu
import de.kjell.zencompanion.ui.components.BookmarkSaveSheet
import de.kjell.zencompanion.ui.sheets.SendToDeviceSheet
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import de.kjell.zencompanion.ui.theme.ZenTheme
import de.kjell.zencompanion.ui.theme.Nebelwald
import de.kjell.zencompanion.ui.theme.nebelwaldBackground
import de.kjell.zencompanion.ui.theme.liftBorder
import de.kjell.zencompanion.ui.theme.zenMenuItemColors
import de.kjell.zencompanion.util.Haptics
import de.kjell.zencompanion.webapp.sharePage
import de.kjell.zencompanion.webapp.shareUrl
import de.kjell.zencompanion.util.PageTitle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mutable scroll bookkeeping: read on every packet, never rendered directly. */
private class ScrollTracker {
    var lastY = 0
    var downRun = 0
}

/** How far the tapped card has grown when it covers the screen to the eye. */
private const val CardFilledScreen = 0.985f

/** Space between two pages while they slide past each other. */
private val PageGap = 12.dp

/**
 * Whether the first frame shows a page rather than the deck, which decides
 * whether the page's chrome is drawn and where the deck stands.
 *
 * The deck's own saved state is what decides it, not how the browser was
 * opened: a recreated activity (a system theme flip, a font-size change) asks
 * for its launch destination's "overview first" again while the restored
 * state may already sit on a page. Starting from the launch request alone
 * left the page's chrome invisible until the deck was left and re-entered.
 */
internal fun showsPageOnFirstFrame(overviewShowing: Boolean): Boolean = !overviewShowing

/**
 * The drawer asked for a page the browser has not shown yet. [seen] is the
 * count the screen read while it composed, so a request that arrived before
 * the collector started still counts: the link a launch carries opens from an
 * effect that runs first, and its overview has to go for the page all the
 * same.
 */
internal fun pageRequestedSince(requests: Int, seen: Int): Boolean = requests > seen

/**
 * The browser: the page on screen with its chrome, and the overview of the open pages over it.
 * The pages themselves live in [pages]; closing this screen does not end them.
 */
@Composable
fun MiniBrowserScreen(
    pages: BrowserPages,
    /** Signed out the browser is the same, without the pin path. */
    signedIn: Boolean,
    /** Opened from the count on home: the overview first, no page yet. */
    startsInOverview: Boolean,
    /** A cold start onto the page that was on screen last. */
    startsOnLastPage: Boolean = false,
    /** Set when the app came back without its pages, after the process died. */
    launchUrl: String?,
    launchTitle: String?,
    currentSpace: ZenSpaces.ZenSpace,
    allSpaces: List<ZenSpaces.ZenSpace>,
    browserRepository: BrowserRepository,
    /** Darken every page through Dark Reader, when [forceDarkSchedule] says. */
    forceDark: Boolean,
    /** The page menu's own switch for it. */
    onSetForceDark: (Boolean) -> Unit,
    /** Always, or only while the device is dark. */
    forceDarkSchedule: ForceDarkSchedule,
    /** Minimal controls: the page keeps only the dock, with the rest in the menu. */
    minimalChrome: Boolean = false,
    /** Compact controls: one row with the address between the tabs and the menu. */
    compactChrome: Boolean = false,
    /** How the open pages are arranged: the app switcher or a two-column grid. */
    tabLayout: TabLayout = TabLayout.APP_SWITCHER,
    /** A pinch in the tab switcher chose the other layout. */
    onSetTabLayout: (TabLayout) -> Unit = {},
    /** A long press on a link previews it; off falls back to the plain menu. */
    linkPreviews: Boolean = true,
    /** Sends the current page to another device of this account. */
    sendTabProvider: SendTabProvider,
    /** The essentials row of the search layer, resolved from its source. */
    essentials: List<SearchEssential> = emptyList(),
    /** Bumped to bring up the tab switcher from outside, e.g. from a widget. */
    overviewRequests: Int = 0,
    /** The browser goes with nothing left on screen. */
    onDismiss: () -> Unit,
    /** The deck's Settings button; nil on screens without a settings sheet. */
    onOpenSettings: (() -> Unit)? = null,
    /** The page menu's Extensions page leads to their settings. */
    onManageExtensions: () -> Unit = {},
    /** The Zen archive, its content handed to the history sheet; nil signed out. */
    zenArchive: (@Composable (onOpenUrl: (String) -> Unit) -> Unit)? = null,
    /** When unused tabs are archived, shown and changed at the archive's top. */
    keptPageLifetime: KeptPageLifetime,
    onSetKeptPageLifetime: (KeptPageLifetime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // The spaces behind the browser, when this screen is the app's screen:
    // then the browser never leaves, it only gets out of the spaces' way.
    val drawer = LocalSpacesDrawer.current
    var showOverview by rememberSaveable { mutableStateOf(startsInOverview) }
    /** The browser's own history is up. It belongs to the browser, not to a
     *  page: the overview opened from home has no page behind it. */
    var historyVisible by rememberSaveable { mutableStateOf(false) }
    // The archive comes up on its history page, not on the closed tabs.
    var archiveShowsVisits by rememberSaveable { mutableStateOf(false) }
    /** The downloads list, kept the same way as the history beside it. */
    var downloadsVisible by rememberSaveable { mutableStateOf(false) }
    // Still set after the process died: the page to come back to is then the
    // last one in use, not the one this browser was first opened with.
    var launched by rememberSaveable { mutableStateOf(false) }
    // Runs once, inside the first composition: everything below reads the page it opens.
    @Suppress("RememberReturnType")
    remember {
        pages.updateSpaces(allSpaces, currentSpace.id)
        if (pages.active == null && !startsInOverview && !pages.isLinkSheet) {
            // A cold start onto the last page: it is simply there, with no way
            // in of its own. Otherwise the page a choice in the spaces brought.
            val lastUsed = if (launched || startsOnLastPage) {
                pages.store.pages.value.maxByOrNull { it.lastUsedAt }
            } else {
                null
            }
            if (lastUsed != null) pages.activate(lastUsed.id) else pages.open(launchUrl, launchTitle)
        }
        launched = true
    }
    // Every page's pin path reads the spaces from its view model. A sign-in,
    // a sync or an entry into demo after this screen first composed must reach
    // the pages as well: the remember above ran once, when there were no
    // spaces yet, and a page opened afterwards inherits that empty list — its
    // "Save to Zen…" would open nothing.
    LaunchedEffect(allSpaces, currentSpace.id) {
        pages.updateSpaces(allSpaces, currentSpace.id)
    }
    val openPages by pages.store.pages.collectAsState()
    val splits by pages.store.splits.collectAsState()
    val tabCount = remember(openPages, splits) { pages.store.tabs().size }
    val session = pages.active
    val activeSplitNow = remember(splits, session?.id) {
        session?.let { active -> splits.firstOrNull { it.firstId == active.id || it.secondId == active.id } }
    }
    // Minimal and compact controls remove the page's upper row: the deck and the cards below
    // it then leave only the dock's height free, the same as the page does.
    val minimalPageBand = (minimalChrome || compactChrome) && (drawer != null || pages.isLinkSheet) &&
        openPages.firstOrNull { it.id == session?.id }?.url.orEmpty().isNotEmpty()
    // The reader covers this page the way the overview does: while it is open
    // the download question cannot be shown, so automatic preparation waits.
    val readerOpen = session?.let { active ->
        // Only the answer, not every change of the page's state: this screen
        // is the deck, the cards and the page in one.
        val open by remember(active) {
            active.viewModel.state.map { it.readerArticle != null }.distinctUntilChanged()
        }.collectAsState(active.viewModel.state.value.readerArticle != null)
        open
    } ?: false
    // A page that just came on screen can ask for the language pack it needs:
    // the download question is only shown on the page the reader looks at.
    // The site rule may have changed while this tab waited in the background,
    // so the current document is checked again before the run resumes. The tab
    // overview and the reader cover the page without changing the active tab,
    // so closing either counts as the page coming on screen.
    LaunchedEffect(session?.id, showOverview, readerOpen) {
        if (showOverview || readerOpen) return@LaunchedEffect
        val tab = session ?: return@LaunchedEffect
        // The rules and the tab's memory are read again now, not replayed from
        // when the run was first asked for: the reader may have changed a rule
        // while the page waited. Null blocks the run.
        // An automatic download question still waiting on this page reads the
        // rule too: another page may have marked the site "Never" meanwhile.
        tab.translation.revalidateDownloadPrompt()
        tab.translation.pageBecameActive(
            autoTranslationTrigger(context, tab, tab.viewModel.state.value.currentUrl),
        )
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val statusBars = WindowInsets.statusBars
    val navigationInset = dockNavigationInset()
    val bottomBand = with(density) {
        pageBottomBand(navigationInset, minimalPageBand).toPx()
    }
    /** The status bar's strip above the page: a card leaves it out. */
    val topBand = statusBars.getTop(density).toFloat()
    var screen by remember { mutableStateOf(Size.Zero) }
    val layoutDirection = LocalLayoutDirection.current
    val windowSize = LocalWindowInfo.current.containerSize
    val splitScreenPx = if (screen.width > 0f && screen.height > 0f) {
        screen
    } else {
        Size(windowSize.width.toFloat(), windowSize.height.toFloat())
    }
    val splitLayout = SplitCardLayout(
        screen = Size(
            splitScreenPx.width / density.density,
            splitScreenPx.height / density.density,
        ),
        top = topBand / density.density,
        leading = with(density) {
            WindowInsets.safeDrawing.getLeft(this, layoutDirection).toDp().value
        },
        trailing = with(density) {
            WindowInsets.safeDrawing.getRight(this, layoutDirection).toDp().value
        },
    )

    val startsOnPage = showsPageOnFirstFrame(showOverview)
    /**
     * How far the deck has come in: 0 is only the page, 1 is the whole deck.
     * The pull writes it in the event that moved the finger ([DragValue]), so
     * the deck follows the finger with no coroutine in between.
     */
    val overviewReveal = remember { DragValue(if (startsOnPage) 0f else 1f) }
    /**
     * The whole browser, deck, cards and dock in one. From home there is no
     * page to shrink into its card, so the overview comes and goes as one
     * layer instead of a backdrop fading under cards that stand there.
     */
    // Recreated on a page picked from the deck, the page simply stays.
    val screenFade = remember { Animatable(if (startsOnPage) 1f else 0f) }
    /** The deck's cards above the page's own, once it has landed. */
    val aheadReveal = remember { Animatable(1f) }
    /** The live page between full screen and its card, moved by the finger itself. */
    val poseX = remember { DragValue(0f) }
    val poseY = remember { DragValue(0f) }
    val poseScale = remember { DragValue(1f) }
    /** How much of the strip under the page has been cut away. */
    val poseBandCut = remember { DragValue(0f) }
    /** 0 is the page on screen, 1 its card: a split leaves safe-area strips behind. */
    val poseLift = remember { DragValue(0f) }
    // A page on screen wears its chrome from the first frame, including after the
    // activity is recreated (theme flip, rotation): only a deck that is actually
    // showing has none to show.
    val chromeAlpha = remember { DragValue(if (startsOnPage) 1f else 0f) }
    /** How far the tapped card has grown back into its page. */
    val cardExpansion = remember { Animatable(0f) }
    /**
     * While a card grows back into its page, the page's bar already stands
     * over the deck at the foot of the screen and fades in as the deck's dock
     * fades out: the one set of controls turns into the other in the move.
     */
    val barOverDeck = remember { Animatable(0f) }
    /**
     * The overview's dock stands in for the page's while the page and the
     * deck trade places, morphing from one to the other ([dockMorph]: 0 the
     * overview's, 1 the page's), so there is one dock that changes, never one
     * going and another coming.
     */
    var dockHandoff by remember { mutableStateOf(false) }
    val dockMorph = remember { DragValue(0f) }
    /**
     * The page pulled up by its pill: it has no dock for the overview's to stand
     * in for, so that one only fades, in its own shape, also on the way back.
     */
    var pillPageId by remember { mutableStateOf<String?>(null) }
    var overviewControls by remember { mutableStateOf(showOverview) }
    /** A card's menu is up in the overview. */
    var cardMenuShown by remember { mutableStateOf(false) }
    /** The page is above the deck, moving with the finger or landing on its card. */
    var pageFloats by remember { mutableStateOf(false) }
    /** How far a private page's cover has come over it in the move. */
    val privateCoverFade = remember { Animatable(0f) }
    /** A private card opened from the deck: its cover stays over the page, fading into it. */
    var privateCoverHolds by remember { mutableStateOf(false) }
    LaunchedEffect(pageFloats) { if (!pageFloats && !privateCoverHolds) privateCoverFade.snapTo(0f) }
    // The link sheet has no private pages, and the tabs' lock is not its to move.
    if (!pages.isLinkSheet) PrivateLockEvents(
        pages = pages,
        session = session,
        showOverview = showOverview,
        pageFloats = pageFloats,
    )
    /** The pull has let go for the overview; the bar takes no new one. */
    var committingPull by remember { mutableStateOf(false) }
    var pullPassedPoint by remember { mutableStateOf(false) }
    /** Why pinning a page from the overview failed. */
    var pinErrorRes by remember { mutableStateOf<Int?>(null) }
    /** A card's page whose bookmark sheet the overview hosts (not the page on screen). */
    var cardBookmarkSession by remember { mutableStateOf<PageSession?>(null) }
    /** The page being sent to another device, address and title: a card's or the one on screen. */
    var sendTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    /** Groups and Split Views whose save failed: another try writes the same records. */
    val failedSaves = remember { FailedSaves() }
    var confirmCloseAll by remember { mutableStateOf(false) }
    var archiveMenuOpen by remember { mutableStateOf(false) }
    /** The card the page stands in for; it shows once the page lands. */
    var hiddenCardId by remember { mutableStateOf<String?>(null) }
    var expandingCardId by remember { mutableStateOf<String?>(null) }
    /** The bar was swiped while an opened card still lay over its loading page. */
    val swipedUnderCard = remember { booleanArrayOf(false) }
    /** Where the grid's cells sit, for the page to fly into and out of. */
    val gridFrames = remember { GridCardFrames() }
    /** How far a new page has come in over the overview. */
    val newPageFade = remember { DragValue(0f) }
    /** How far a search given up has gone down off the screen, 0 to 1. */
    val searchDrop = remember { DragValue(0f) }
    /** A new page coming in over the overview: it must not join the deck while that goes. */
    var excludedCardId by remember { mutableStateOf<String?>(null) }
    /** A new deck each time the page leaves for it, with the order fresh. */
    var deckGeneration by remember { mutableIntStateOf(0) }
    /** Every move of the overview replaces the one before; only the last one finishes. */
    val move = remember { arrayOfNulls<Job>(1) }

    fun transition(fadesOut: Boolean = false, block: suspend CoroutineScope.() -> Unit) {
        move[0]?.cancel()
        move[0] = scope.launch {
            // A move that cuts the overview's fade-out short brings it all back.
            if (!fadesOut && screenFade.value < 1f) launch { screenFade.animateTo(1f, tween(150)) }
            block()
        }
    }

    val deckCardCorner = rememberDeckCardCornerPx()
    var floatCorner by remember { mutableStateOf(0f) }
    /** The scale of the card the flying page is heading for, or comes from. */
    var floatCardScale by remember { mutableStateOf(1f) }
    /** The live split is on its way to or from its card in the tab switcher. */
    val splitFlightActive = activeSplitNow != null && (pageFloats || privateCoverHolds)

    /** The split's visible page rectangle in screen pixels. */
    fun splitPagePx(): Rect {
        val d = density.density
        val page = splitLayout.page
        return Rect(page.left * d, page.top * d, page.right * d, page.bottom * d)
    }

    /** The tab group the overview shows; null at its top level. */
    var overviewGroupId by rememberSaveable { mutableStateOf<String?>(null) }

    /** Whether the overview has been up: only then is there a level to go back to. */
    val overviewSeen = rememberSaveable { booleanArrayOf(false) }
    SideEffect { if (showOverview) overviewSeen[0] = true }

    /**
     * Where the overview comes up for a page: on the level the reader left it
     * at. The page's own group before it was ever up, and once the page has no
     * card on that level: taken out of the group, say, or the group is gone.
     */
    fun overviewLevel(pageId: String?): String? {
        if (pageId == null) return overviewGroupId?.takeIf { pages.store.group(it) != null }
        val known = overviewSeen[0] && pages.store.cards(overviewGroupId).any { it.contains(pageId) }
        return if (known) overviewGroupId else pages.store.page(pageId)?.groupId
    }

    /** The card a page lands on: its group's at the overview's top level. */
    fun cardIdOf(pageId: String): String =
        pages.store.page(pageId)?.groupId?.takeIf { overviewGroupId == null } ?: pageId

    fun activeDeckIndex(): Int {
        val ordered = pages.store.cards(overviewGroupId)
        val activeId = pages.active?.id
        val found = if (activeId != null) ordered.indexOfFirst { it.contains(activeId) } else -1
        return found.takeIf { it >= 0 } ?: (ordered.size - 1).coerceAtLeast(0)
    }

    /**
     * Where the page has to be to lie exactly on its grid cell: the cell's
     * width, its top edge, and only as much of the page as the cell shows.
     * Null until the grid has laid the cell out.
     */
    fun gridCardPose(): PageCardPose? {
        val id = pages.active?.id ?: return null
        val cell = gridFrames.bounds(cardIdOf(id)) ?: return null
        if (activeSplitNow != null) {
            val pose = splitCardPoseFor(
                screen = screen,
                page = splitPagePx(),
                card = cell,
                cardCorner = with(density) { GridCardCorner.toPx() },
            )
            return PageCardPose(
                x = pose.x,
                y = pose.y,
                scale = pose.scale,
                corner = pose.corner,
                cut = pose.cut,
            )
        }
        val scale = cell.width / screen.width
        return PageCardPose(
            x = cell.center.x - screen.width / 2f,
            // Scaled about the bottom edge: the page's top below the status
            // bar's strip lands on the cell's top.
            y = cell.top - topBand * scale + screen.height * scale - screen.height,
            scale = scale,
            corner = with(density) { GridCardCorner.toPx() } / scale,
            cut = (screen.height - topBand - cell.height / scale).coerceAtLeast(0f),
        )
    }

    /** Where the page has to be to lie exactly on its card. */
    fun cardPose(): PageCardPose? {
        if (screen.width <= 0f || screen.height <= 0f) return null
        if (tabLayout == TabLayout.GRID) return gridCardPose()
        val deck = PageDeckGeometry(screen, pages.store.cards(overviewGroupId).size, bottomBand, topBand, density.density)
        val place = activeDeckIndex().toFloat()
        val card = deck.frame(place, place)
        if (activeSplitNow != null) {
            val pose = splitCardPoseFor(
                screen = screen,
                page = splitPagePx(),
                card = card,
                cardCorner = deckCardCorner,
            )
            return PageCardPose(
                x = pose.x,
                y = pose.y,
                scale = pose.scale,
                corner = pose.corner,
                cut = pose.cut,
            )
        }
        val scale = card.width / screen.width
        return PageCardPose(
            x = card.center.x - screen.width / 2f,
            // The screen's bottom edge lies a scaled strip below the card's.
            y = card.bottom + bottomBand * scale - screen.height,
            scale = scale,
            corner = deckCardCorner / scale,
            cut = bottomBand,
        )
    }

    fun settleFloatingPage() {
        scope.launch {
            poseX.snap(0f)
            poseY.snap(0f)
            poseScale.snap(1f)
            poseBandCut.snap(0f)
            poseLift.snap(0f)
            overviewReveal.snap(1f)
            aheadReveal.snapTo(1f)
            chromeAlpha.snap(0f)
        }
        hiddenCardId = null
        pageFloats = false
        committingPull = false
        dockHandoff = false
    }

    /** The finger took hold of the page: the deck goes in behind it right away. */
    fun beginPagePull(fromPill: Boolean = false) {
        val page = pages.active ?: return
        if (committingPull) return
        move[0]?.cancel()
        pullPassedPoint = false
        // A page can pass its lifetime while the browser stays on screen: the
        // list about to come up must not hold one that has.
        pages.closeExpired()
        // A card may still be growing into this page, and that deck has its
        // focus and order from before. A page coming back keeps its deck.
        if (!pageFloats) {
            deckGeneration++
            overviewGroupId = overviewLevel(page.id)
            // The new grid lays its cells out afresh; the old places are stale.
            gridFrames.clear()
        }
        expandingCardId = null
        excludedCardId = null
        scope.launch {
            cardExpansion.snapTo(0f)
            aheadReveal.snapTo(if (activeDeckIndex() < pages.store.cards(overviewGroupId).size - 1) 0f else 1f)
        }
        page.viewModel.collapseMenu()
        hiddenCardId = cardIdOf(page.id)
        cardPose()?.let {
            floatCorner = it.corner
            floatCardScale = it.scale
        }
        poseLift.snap(0f)
        pageFloats = true
        // A card's cover cut short on its way out is this flight's now.
        privateCoverHolds = false
        // Faded in as the page lifts off: covered from the start, without a cut.
        if (pages.frontTabIsPrivate()) scope.launch { privateCoverFade.animateTo(1f, tween(220)) }
        // Covered from this moment, before the next frame says so: a page
        // still preparing may not claim the download question behind the deck.
        page.onScreen = false
        pillPageId = page.id.takeIf { fromPill }
        dockHandoff = true
        dockMorph.snap(1f)
        showOverview = true
        // Beside the split picker the page has only half its height, no picture for its card.
        if (pages.store.isSettingUpSplit) return
        val members = pages.store.tabContaining(page.id)?.pages?.map { it.id } ?: listOf(page.id)
        for (memberId in members) pages.session(memberId)?.let(pages::capture)
    }

    /** The page shrinks under the finger, bottom edge with the finger, the deck coming in around it. */
    fun updatePagePull(translation: Offset) {
        if (!pageFloats || committingPull) return
        val card = cardPose() ?: return
        val travel = max(screen.height * 0.32f, 1f)
        val progress = (-translation.y / travel).coerceIn(0f, 1f)
        val eased = 1f - (1f - progress).pow(1.7f)
        val appearing = ((progress - 0.03f) / 0.52f).coerceIn(0f, 1f)
        val scale = 1f - (1f - card.scale) * eased
        // The whole page under the finger, bottom edge with it, the way it
        // goes into the app switcher: a grid cell's cut, taken from the
        // bottom while the finger goes up, pulled the page down against it.
        // The landing cuts it to the cell (see `landOnCard`).
        val dragCut = min(card.cut, bottomBand)
        // The page's corner is the card's from the first point on.
        floatCorner = card.corner
        floatCardScale = card.scale
        // All of these in this frame: a launch per pointer event queued them
        // behind each other, and the page trailed the finger.
        poseX.snap(translation.x * 0.6f)
        poseY.snap(min(0f, translation.y))
        poseScale.snap(scale)
        poseBandCut.snap(dragCut * eased)
        poseLift.snap(eased)
        overviewReveal.snap(appearing * appearing * (3f - 2f * appearing))
        chromeAlpha.snap(1f - ((progress - 0.1f) / 0.3f).coerceIn(0f, 1f))
        dockMorph.snap(1f - appearing)
        val passed = progress > PullCommitPoint
        if (passed != pullPassedPoint) {
            pullPassedPoint = passed
            if (passed) Haptics.perform(context, Haptics.Kind.SELECTION)
        }
    }

    /**
     * The page lands on its card at the finger's speed; the card takes over once it is there.
     * The dock's button has no finger to follow, so it takes a stiffer, shorter way.
     */
    fun landOnCard(velocity: Float, stiffness: Float = 300f) {
        val card = cardPose()
        if (card == null) {
            settleFloatingPage()
            pages.active?.onScreen = false
            showOverview = true
            overviewControls = true
            return
        }
        committingPull = true
        overviewControls = true
        floatCorner = card.corner
        floatCardScale = card.scale
        transition {
            launch { chromeAlpha.animateTo(0f, tween(120)) }
            val spec = spring<Float>(stiffness = stiffness, visibilityThreshold = 0.5f)
            listOf(
                launch { dockMorph.animateTo(0f, spring(stiffness = stiffness, visibilityThreshold = 0.002f)) },
                launch { poseX.animateTo(card.x, spec) },
                launch { poseY.animateTo(card.y, spec, initialVelocity = velocity) },
                launch { poseScale.animateTo(card.scale, spring(stiffness = stiffness, visibilityThreshold = 0.001f)) },
                launch { poseBandCut.animateTo(card.cut, spec) },
                launch { poseLift.animateTo(1f, spring(stiffness = stiffness, visibilityThreshold = 0.001f)) },
                launch { overviewReveal.animateTo(1f, spring(stiffness = stiffness, visibilityThreshold = 0.002f)) },
            ).joinAll()
            hiddenCardId = null
            pageFloats = false
            committingPull = false
            dockHandoff = false
            poseX.snap(0f)
            poseY.snap(0f)
            poseScale.snap(1f)
            poseBandCut.snap(0f)
            poseLift.snap(0f)
            aheadReveal.animateTo(1f, spring(stiffness = 400f, visibilityThreshold = 0.002f))
        }
    }

    /** The pull was too short, or came back down: the page takes the screen again. */
    fun returnPage() {
        committingPull = false
        overviewControls = false
        excludedCardId = null
        transition {
            val spec = spring<Float>(stiffness = 400f, visibilityThreshold = 0.5f)
            listOf(
                launch { poseX.animateTo(0f, spec) },
                launch { poseY.animateTo(0f, spec) },
                launch { poseScale.animateTo(1f, spring(stiffness = 400f, visibilityThreshold = 0.001f)) },
                launch { poseBandCut.animateTo(0f, spec) },
                launch { poseLift.animateTo(0f, spec) },
                launch { overviewReveal.animateTo(0f, spring(stiffness = 400f, visibilityThreshold = 0.002f)) },
                launch { chromeAlpha.animateTo(1f, tween(180)) },
                launch { dockMorph.animateTo(1f, spring(stiffness = 400f, visibilityThreshold = 0.002f)) },
                launch { privateCoverFade.animateTo(0f, tween(250)) },
            ).joinAll()
            showOverview = false
            dockHandoff = false
            pageFloats = false
            hiddenCardId = null
            poseLift.snap(0f)
            aheadReveal.snapTo(1f)
        }
    }

    /** Whether the page goes on to the tab switcher. */
    fun endPagePull(end: PagePullEnd): Boolean {
        if (!pageFloats || committingPull) return false
        val travel = max(screen.height * 0.32f, 1f)
        val progress = -end.translation.y / travel
        val opens = !end.cancelled && end.velocity < 750f &&
            (progress > PullCommitPoint || end.velocity < -1050f)
        if (opens) landOnCard(end.velocity) else returnPage()
        return opens
    }

    /** The dock's button takes the same way the finger does. */
    fun openOverview() {
        beginPagePull()
        scope.launch {
            // The deck has to be on screen for its way in to animate, and the
            // grid has to have laid out the cell the page lands on.
            withFrameNanos { }
            withFrameNanos { }
            var waited = 0
            while (cardPose() == null && waited++ < 15) withFrameNanos { }
            if (pageFloats && !committingPull) landOnCard(0f, stiffness = 480f)
        }
    }

    fun fadeOverviewOut() {
        overviewControls = false
        transition(fadesOut = true) {
            // Only ever without a page: nothing stays behind the deck, so all of it goes.
            screenFade.animateTo(0f, tween(200))
            showOverview = false
            chromeAlpha.snap(1f)
        }
    }

    /**
     * The browser stays on the spaces: with no page under the overview, the
     * overview fades in instead of the browser going.
     */
    fun fadeOverviewIn() {
        if (showOverview) return
        // Same as the finger's way in: the list closes what ran out of time
        // before the reader sees it.
        pages.closeExpired()
        hiddenCardId = null
        expandingCardId = null
        excludedCardId = null
        pageFloats = false
        committingPull = false
        overviewControls = true
        dockHandoff = false
        overviewGroupId = overviewLevel(pages.active?.id)
        showOverview = true
        transition {
            cardExpansion.snapTo(0f)
            poseX.snap(0f)
            poseY.snap(0f)
            poseScale.snap(1f)
            poseBandCut.snap(0f)
            poseLift.snap(0f)
            aheadReveal.snapTo(1f)
            overviewReveal.snap(0f)
            chromeAlpha.snap(0f)
            overviewReveal.animateTo(1f, tween(220))
        }
    }

    // A widget's Tabs: the tab switcher, the way the dock's button opens it.
    LaunchedEffect(overviewRequests) {
        if (overviewRequests == 0 || showOverview) return@LaunchedEffect
        if (pages.active != null) openOverview() else fadeOverviewIn()
    }

    /**
     * A page was chosen in the spaces: it is already the active one, so the
     * overview goes at once, without a move of its own, and the page shows
     * under the drawer as it closes.
     */
    fun leaveOverviewAtOnce() {
        if (!showOverview) return
        hiddenCardId = null
        expandingCardId = null
        excludedCardId = null
        pageFloats = false
        committingPull = false
        overviewControls = false
        dockHandoff = false
        transition {
            overviewReveal.snap(0f)
            aheadReveal.snapTo(1f)
            cardExpansion.snapTo(0f)
            poseX.snap(0f)
            poseY.snap(0f)
            poseScale.snap(1f)
            poseBandCut.snap(0f)
            poseLift.snap(0f)
            chromeAlpha.snap(1f)
        }
        showOverview = false
    }

    /**
     * The way out of the browser. With the spaces behind it the browser never
     * goes: the page closes and its overview comes in.
     */
    fun leaveBrowser() {
        if (pages.isLinkSheet) {
            // The page goes once the sheet is off the screen.
            onDismiss()
            return
        }
        if (drawer == null) {
            pages.leaveBrowser()
            onDismiss()
            return
        }
        pages.active?.let { pages.close(it.id) }
        if (!showOverview) fadeOverviewIn()
    }

    /**
     * A page that was asleep has an empty view at first, and taking the card
     * away would flash it. The card stays until the page has loaded, briefly.
     */
    suspend fun awaitFirstPaint(page: PageSession, paintsBefore: Int) {
        var sawLoading = false
        repeat(80) {
            // Already going on from here, by a swipe or the plus: the card
            // would cover the way there.
            if (swipedUnderCard[0]) return
            val active = pages.active?.id ?: return
            if (pages.store.tabContaining(active)?.page(page.id) == null) return
            val state = page.viewModel.state.value
            if (state.isLoading) sawLoading = true
            // The first drawn frame is enough: the card only has to hide an empty view.
            if (page.paintCount > paintsBefore) return
            if (page.viewModel.progress.value >= 0.9f || (sawLoading && !state.isLoading)) return
            delay(50)
        }
    }

    /**
     * The tapped card grows to the whole screen inside the deck, so the cards
     * lying on it run off over it. The live page takes over under the finished
     * card: a cut, the card shows this very page.
     */
    fun closeOverview(page: OpenPage) {
        if (expandingCardId != null) return
        if (pageFloats) {
            // Tapped while the page was still landing.
            if (page.id == pages.active?.id) {
                returnPage()
                return
            }
            settleFloatingPage()
        }
        // Both halves of a split wake up, and each has to have painted.
        val asleep = pages.store.tabContaining(page.id)?.pages.orEmpty()
            .mapNotNull { pages.session(it.id) }
            .filter { it.pageView == null }
            .map { it to it.paintCount }
        // Chosen here, it is the current page at once. The deck's order still
        // holds for a moment, so going straight back to the deck — or swiping
        // from the page — finds the tab where it was, not already at the front.
        pages.beginSwitching()
        pages.activate(page.id)
        pages.finishSwitching(afterMs = BrowserPages.CHOSEN_SETTLE_MS)
        // A page can come back from elsewhere, the history say, while the
        // overview shows another level: the deck then only fades over it.
        val hasCard = pages.store.cards(overviewGroupId).any { it.group == null && it.contains(page.id) }
        overviewControls = false
        swipedUnderCard[0] = false
        // In the grid the card grows out of its cell the same way, while the
        // other cells fade (see `OpenPagesOverview`).
        expandingCardId = page.id.takeIf { hasCard }
        if (pages.frontTabIsPrivate()) {
            privateCoverHolds = true
            scope.launch { privateCoverFade.snapTo(1f) }
        }
        if (pillPageId != page.id) pillPageId = null
        dockHandoff = true
        dockMorph.snap(0f)
        transition {
            chromeAlpha.snap(1f)
            launch { barOverDeck.animateTo(1f, tween(220, delayMillis = 60)) }
            launch { dockMorph.animateTo(1f, DeckOpenSpring) }
            launch { overviewReveal.animateTo(0f, DeckOpenSpring) }
            // The spring's last stretch is invisible; the page takes over
            // once the card fills the screen to the eye, not when the
            // spring rests.
            val expanding = launch { cardExpansion.animateTo(1f, DeckOpenSpring) }
            snapshotFlow { cardExpansion.value >= CardFilledScreen }.first { it }
            coroutineScope {
                for ((member, paintsBefore) in asleep) {
                    launch { awaitFirstPaint(member, paintsBefore) }
                }
            }
            expanding.cancel()
            showOverview = false
            expandingCardId = null
            cardExpansion.snapTo(0f)
            // The card's cover is the page's now, and fades into the site.
            if (privateCoverHolds) {
                scope.launch {
                    privateCoverFade.animateTo(0f, tween(280))
                    privateCoverHolds = false
                }
            }
            // The bar has been over the deck since the card began to grow.
            barOverDeck.snapTo(0f)
            dockMorph.snap(1f)
            dockHandoff = false
        }
        // Cut short, the bar goes back under the page as usual.
        // Cut short, the card's hold on the overview ends with it too.
        move[0]?.invokeOnCompletion { cause ->
            scope.launch {
                barOverDeck.snapTo(0f)
                if (cause != null) {
                    expandingCardId = null
                    // Unless a pull cut it short: the dock is that one's now.
                    if (!pageFloats) dockHandoff = false
                }
            }
        }
    }

    /**
     * The overview's plus. The new page comes in over the overview on the same
     * fog, so the ground stays as it is and only what the overview has on it
     * fades away, while the new page's search rises.
     */
    fun openNewPage(isPrivate: Boolean = false) {
        // The dock is still fading: a second tap belongs to the same new page.
        // A page still landing on its card waits too, or the new one would
        // take over its pose.
        if (excludedCardId != null || committingPull) return
        pages.releaseSwitchingOrder()
        newPageFade.snap(0f)
        val arriving = pages.open(null, groupId = overviewGroupId)
        if (isPrivate) pages.setPrivate(arriving, true)
        arriving.openedFromTabSwitcher = true
        arriving.startSearchHeld()
        // The deck stays as it was while it goes: no card joins it on the way out.
        excludedCardId = arriving.id
        overviewControls = false
        transition {
            chromeAlpha.snap(0f)
            arriving.releaseSearchOnceBuilt()
            // The search is there at once; what it covers takes its time to go.
            listOf(
                launch { chromeAlpha.animateTo(1f, tween(180)) },
                launch { newPageFade.animateTo(1f, tween(NewPageFadeMs)) },
            ).joinAll()
            showOverview = false
            overviewReveal.snap(0f)
            excludedCardId = null
        }
        // Cut short by another move, the field must not be left waiting.
        move[0]?.invokeOnCompletion { arriving.holdsSearch = false }
    }

    /**
     * A new page given up goes back to the overview it came from, the way it
     * came: the fog stays, the cards fade in on it, and the search goes down.
     * The page ends once it is out of sight.
     */
    fun returnToOverview(leaving: PageSession) {
        // Already on its way: the keyboard reports the same ending again.
        if (excludedCardId == leaving.id && overviewControls) return
        leaving.leavingForTabSwitcher = true
        // Given up before the cards were gone, they come back from there.
        if (!showOverview) {
            deckGeneration++
            overviewGroupId = overviewLevel(leaving.id)
            gridFrames.clear()
            newPageFade.snap(1f)
        }
        hiddenCardId = null
        expandingCardId = null
        pageFloats = false
        committingPull = false
        dockHandoff = false
        excludedCardId = leaving.id
        overviewControls = true
        showOverview = true
        transition {
            cardExpansion.snapTo(0f)
            poseX.snap(0f)
            poseY.snap(0f)
            poseScale.snap(1f)
            poseBandCut.snap(0f)
            poseLift.snap(0f)
            aheadReveal.snapTo(1f)
            overviewReveal.snap(1f)
            listOf(
                launch { searchDrop.animateTo(1f, tween(NewPageFadeMs)) },
                launch { newPageFade.animateTo(0f, tween(NewPageFadeMs)) },
            ).joinAll()
            chromeAlpha.snap(0f)
        }
        // Also when another move cuts this one short.
        move[0]?.invokeOnCompletion {
            pages.discard(leaving.id)
            if (excludedCardId == leaving.id) excludedCardId = null
            searchDrop.snap(0f)
        }
    }

    /** From home the overview fades in over the spaces; a recreated screen just comes back. */
    LaunchedEffect(Unit) {
        if (showOverview) {
            // The frame that builds the deck and loads its pictures is slow;
            // a fade started under it would skip its start.
            withFrameNanos { }
            withFrameNanos { }
            screenFade.animateTo(1f, tween(220))
        }
    }

    // The overview stays up empty, like Safari's; its Done goes. With the
    // spaces behind it the browser stays, so the overview comes in instead.
    LaunchedEffect(session == null, showOverview, drawer) {
        if (session != null || showOverview) return@LaunchedEffect
        if (drawer == null) onDismiss() else fadeOverviewIn()
    }

    // A page chosen in the spaces: the drawer closes over it, so the overview
    // goes at once. The count from composition is the one it already had: a
    // request that arrived before this collector started — the launch's own
    // link, whose effect runs first — takes the overview away too.
    val pageRequestsAtStart = remember(drawer) { drawer?.pageRequests ?: 0 }
    LaunchedEffect(drawer) {
        val spaces = drawer ?: return@LaunchedEffect
        var seen = pageRequestsAtStart
        snapshotFlow { spaces.pageRequests }.collect { requests ->
            if (!pageRequestedSince(requests, seen)) return@collect
            seen = requests
            // A link from another app comes while any of them may be open.
            historyVisible = false
            downloadsVisible = false
            leaveOverviewAtOnce()
        }
    }

    // A link came up in its sheet: nothing of the tabs lies over it.
    LaunchedEffect(pages.isCovered) {
        if (!pages.isCovered) return@LaunchedEffect
        historyVisible = false
        downloadsVisible = false
    }

    /** An address opened over the browser, from the history or the download list. */
    fun openPageAddress(url: String) {
        // A page whose renderer died has no view to load into.
        val active = pages.active
        val view = active?.pageView
        val page = if (active != null && view != null) {
            AppLoadClock.mark(view)
            view.loadUrl(url)
            pages.store.page(active.id)
        } else {
            pages.store.page(pages.open(url).id)
        }
        if (showOverview && page != null) closeOverview(page)
    }

    /** A tab out of the archive, on screen in the browser again. */
    fun reopenClosed(closed: ClosedPage): OpenPage? {
        val reopened = if (closed.originGroupId != null) {
            pages.restoreTab(closed)
        } else {
            val group = if (showOverview) overviewGroupId else pages.active?.id?.let(pages.store::page)?.groupId
            pages.store.page(pages.open(closed.url, title = closed.title, groupId = group).id)
        }
        if (reopened != null) ClosedPages.remove(closed.id)
        return reopened
    }

    fun reopenClosedGroup(entry: ClosedEntry): OpenPage? {
        val addresses = entry.pages.asReversed().map { it.address }
        val reopened = pages.openGroup(entry.group?.name.orEmpty(), addresses, entry.group?.color)
        if (reopened != null) ClosedPages.remove(entry)
        return reopened
    }

    /** The newest row of the archive's closed tabs; null when there is none. */
    fun reopenNewestClosed(): OpenPage? {
        val entry = closedEntries(ClosedPages.entries.value).firstOrNull() ?: return null
        return if (entry.group != null) reopenClosedGroup(entry) else reopenClosed(entry.pages[0])
    }

    /** Back and its keys: a new page still on its way in is given up, otherwise the page comes back. */
    fun leaveOverview() {
        val arriving = excludedCardId?.let { pages.session(it) }
        if (arriving != null) {
            returnToOverview(arriving)
            return
        }
        pages.active?.let { active ->
            pages.store.page(active.id)?.let(::closeOverview)
        } ?: fadeOverviewOut()
    }

    val shortcutTargets = remember { ShortcutTargets() }
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    // Once an opened card fills the screen the bar over it is the page's
    // already, while the page below may still be loading.
    fun pageHasKeys() = !showOverview || (expandingCardId != null && cardExpansion.value >= CardFilledScreen)
    fun overviewShortcut(command: BrowserCommand, press: KeyPress): Boolean {
        // Typing in the new page's search, which is still on its way in.
        if (excludedCardId != null) {
            if (command != BrowserCommand.ESCAPE) return keepsFromPage(command, press)
            leaveOverview()
            return true
        }
        when (command) {
            BrowserCommand.NEW_TAB -> if (overviewControls) openNewPage()
            BrowserCommand.NEW_PRIVATE_TAB -> if (overviewControls) openNewPage(isPrivate = true)
            BrowserCommand.REOPEN_TAB -> if (overviewControls && !committingPull) {
                reopenNewestClosed()?.let(::closeOverview)
            }
            BrowserCommand.TAB_SWITCHER -> if (pages.active != null) leaveOverview()
            BrowserCommand.HISTORY -> if (overviewControls) {
                archiveShowsVisits = true
                historyVisible = true
            }
            BrowserCommand.ESCAPE -> {
                if (shortcutTargets.cards(command, press)) return true
                if (pages.active == null) return false
                leaveOverview()
            }
            else -> return shortcutTargets.cards(command, press)
        }
        return true
    }
    ReceiveShortcuts { command, press ->
        when {
            // A preview takes Back first, and Escape goes the same way.
            command == BrowserCommand.ESCAPE && pages.peek != null && !pages.isCovered -> {
                backDispatcher?.onBackPressed()
                backDispatcher != null
            }
            drawer?.isOpen == true || pages.isCovered || pages.peek != null -> keepsFromPage(command, press)
            pageHasKeys() -> if (pages.active != null) shortcutTargets.page(command, press) else keepsFromPage(command, press)
            else -> overviewShortcut(command, press)
        }
    }

    // Over the deck the status bar goes by the app's background, not the page's.
    val deckIsDark = LocalZenColors.current.background.luminance() < 0.5f
    val systemBarsView = LocalView.current
    DisposableEffect(systemBarsView, overviewControls, deckIsDark) {
        val window = (systemBarsView.context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, systemBarsView) }
        val lightStatusBars = bars?.isAppearanceLightStatusBars
        val lightNavigationBars = bars?.isAppearanceLightNavigationBars
        if (overviewControls) {
            bars?.isAppearanceLightStatusBars = !deckIsDark
            bars?.isAppearanceLightNavigationBars = !deckIsDark
        }
        onDispose {
            if (overviewControls && bars != null && lightStatusBars != null && lightNavigationBars != null) {
                bars.isAppearanceLightStatusBars = lightStatusBars
                bars.isAppearanceLightNavigationBars = lightNavigationBars
            }
        }
    }

    val saveKind = if (signedIn &&
        browserRepository.cachedSnapshot?.normalTabsCapability == ZenSpaces.NormalTabsCapability.ENABLED
    ) {
        browserRepository.saveKind()
    } else {
        SaveKind.PINNED
    }
    // The setting, unless a space takes pinned tabs only.
    fun saveKindIn(spaceId: String): SaveKind =
        if (allSpaces.firstOrNull { it.id == spaceId }?.takesNormalTabs == false) SaveKind.PINNED else saveKind

    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = screenFade.value }
            .onSizeChanged { screen = Size(it.width.toFloat(), it.height.toFloat()) },
    ) {
        // Nothing of the screen behind the browser shows around a flying page:
        // the page's own color lies under it, as it does on iOS.
        if ((pageFloats || privateCoverHolds) && session != null) {
            val floating by session.viewModel.state.collectAsState()
            val under = if (activeSplitNow != null) {
                Color.Black
            } else {
                floating.siteThemeColor.takeIf { floating.pageError == null } ?: MaterialTheme.colorScheme.surface
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(-1f)
                    .background(under),
            )
            // The status bar goes dark with the private page's cover.
            if (session.isPrivate && activeSplitNow == null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(-1f)
                        .graphicsLayer { alpha = privateCoverFade.value }
                        .background(PrivatePageDark),
                )
            }
        }

        if (session != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // A split has no bar strip to show over the growing card:
                    // its panes reach the screen's foot.
                    .zIndex(if (pageFloats || (barOverDeck.value > 0f && activeSplitNow == null) || excludedCardId != null) 2f else 0f)
                    .graphicsLayer {
                        if (!pageFloats && barOverDeck.value > 0f && activeSplitNow == null) {
                            // Only the bar's strip comes over the deck; the
                            // growing card shows the rest.
                            alpha = barOverDeck.value
                            shape = BottomStrip(bottomBand)
                            clip = true
                        } else if (
                            showOverview && !pageFloats && expandingCardId == null && excludedCardId == null &&
                            overviewReveal.value >= 1f && (drawer?.progress ?: 0f) > 0.001f
                        ) {
                            // Whole under the deck's fog. The drawer card's round
                            // corners soften every layer's edge by itself, so a
                            // white page would show there as a thin bright line.
                            alpha = 0f
                        }
                        if (pageFloats) {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            scaleX = poseScale.value
                            scaleY = poseScale.value
                            translationX = poseX.value
                            translationY = poseY.value
                            if (activeSplitNow == null) {
                                // A card is the page alone: the status bar's strip
                                // stays behind, in the page's color under it all.
                                // The top corners round in as the page shrinks.
                                val share = if (floatCardScale < 1f) {
                                    ((1f - poseScale.value) / (1f - floatCardScale)).coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                shape = PageCardClip(floatCorner, floatCorner * share, topBand, poseBandCut.value)
                                clip = true
                                // The same shadow the card has, there from the
                                // moment the page leaves the screen's edges.
                                shadowElevation = 7.dp.toPx() / poseScale.value * overviewReveal.value
                                ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                                spotShadowColor = Color.Black.copy(alpha = 0.3f)
                            } else {
                                // The split draws its own rounded card, cut and
                                // shadow inside the scaled page layer.
                                clip = false
                            }
                        }
                    }
                    .then(if (showOverview) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                CompositionLocalProvider(LocalDockStandIn provides (dockHandoff && showOverview)) {
                BrowserPageScreen(
                    session = session,
                    pages = pages,
                    signedIn = signedIn,
                    pageVisible = !showOverview,
                    pageCount = tabCount,
                    currentSpace = currentSpace,
                    allSpaces = allSpaces,
                    browserRepository = browserRepository,
                    forceDark = forceDark,
                    onSetForceDark = onSetForceDark,
                    forceDarkSchedule = forceDarkSchedule,
                    minimalChrome = minimalChrome,
                    compactChrome = compactChrome,
                    showsLockCover = !showOverview || pageFloats,
                    linkPreviews = linkPreviews,
                    essentials = essentials,
                    chromeAlpha = { chromeAlpha.value },
                    chromeDrop = { searchDrop.value },
                    groundAlpha = { if (excludedCardId != null) newPageFade.value else 1f },
                    // A new page comes in on its own color, not on its way there.
                    colorArrives = excludedCardId != null,
                    splitFlight = if (splitFlightActive) {
                        {
                            val d = density.density.coerceAtLeast(0.01f)
                            SplitFlight(
                                lift = poseLift.value,
                                cut = poseBandCut.value / d,
                                corner = floatCorner / d,
                                cover = privateCoverFade.value.toDouble(),
                            )
                        }
                    } else {
                        null
                    },
                    splitCardLayout = splitLayout,
                    onSwipeStart = { swipedUnderCard[0] = true },
                    onPullStart = ::beginPagePull,
                    onPullChange = ::updatePagePull,
                    onPullEnd = ::endPagePull,
                    onOpenOverview = ::openOverview,
                    onShowOverview = ::fadeOverviewIn,
                    onReturnToOverview = ::returnToOverview,
                    onOpenDownloads = { downloadsVisible = true },
                    onOpenHistory = {
                        archiveShowsVisits = true
                        historyVisible = true
                    },
                    onSendToDevice = { url, title -> sendTarget = url to PageTitle.headline(title, url) },
                    onManageExtensions = onManageExtensions,
                    onLeave = ::leaveBrowser,
                    shortcuts = shortcutTargets,
                    hasShortcuts = ::pageHasKeys,
                    onReopenClosed = ::reopenNewestClosed,
                )
                }
                // On its way to its card the page already is the card: the site
                // never shows in the move. A split covers its private half itself.
                if ((pageFloats || privateCoverHolds) && session.isPrivate && activeSplitNow == null) {
                    PrivatePageCover(
                        Modifier.graphicsLayer { alpha = privateCoverFade.value },
                        // The card shows the page between the status bar and
                        // the bar's band: centered there, nothing moves as it takes over.
                        contentPadding = with(density) {
                            PaddingValues(top = topBand.toDp(), bottom = bottomBand.toDp())
                        },
                    )
                }
            }
        }

        if (showOverview) {
            // Back leaves the overview, not the page underneath. The spaces
            // close first, and with nothing behind the overview the system
            // back may take the app off the screen.
            val backLeavesOverview = drawer == null || (session != null && !drawer.isOpen)
            BackHandler(enabled = backLeavesOverview) { leaveOverview() }
            key(deckGeneration) {
                Box(Modifier.zIndex(1f)) {
                    OpenPagesOverview(
                        pages = pages,
                        openPages = openPages,
                        activeId = pages.active?.id.takeIf { excludedCardId == null },
                        signedIn = signedIn,
                        spaces = allSpaces,
                        saveKind = saveKind,
                        tabLayout = tabLayout,
                        onSetTabLayout = onSetTabLayout,
                        gridFrames = gridFrames,
                        hiddenCardId = hiddenCardId,
                        expandingCardId = expandingCardId,
                        expansion = { cardExpansion.value },
                        excludedCardId = excludedCardId,
                        reveal = { overviewReveal.value },
                        aheadReveal = { aheadReveal.value },
                        topInsetPx = topBand,
                        bottomBandPx = bottomBand,
                        splitLayout = splitLayout,
                        recede = { if (excludedCardId != null) newPageFade.value else 0f },
                        groupId = overviewGroupId,
                        onSetGroupId = { overviewGroupId = it },
                        onOpen = ::closeOverview,
                        onOpenTab = { tab -> closeOverview(pages.store.representative(tab)) },
                        onPin = { tab, destination ->
                            // The tab stays open beside its pin.
                            tab.pages.forEach { pages.store.pinStarted(it.id) }
                            val kind = if (tab.group == null || browserRepository.browser().savesNormalGroups) {
                                saveKindIn(destination.spaceId)
                            } else {
                                SaveKind.PINNED
                            }
                            val folderId = destination.folderId.takeIf { kind == SaveKind.PINNED }
                            val page = tab.primary
                            val place = FailedSaves.Destination(destination.spaceId, folderId, kind)
                            val save = (groupToSave(tab) ?: splitToSave(tab))?.let { failedSaves.resuming(it, place) }
                            scope.launch {
                                try {
                                    // Leaving the browser must not cut the write off.
                                    withContext(NonCancellable) {
                                        if (save != null) {
                                            browserRepository.saveTabs(save, destination.spaceId, folderId, kind)
                                        } else {
                                            browserRepository.addTab(
                                                url = page.url,
                                                title = PageTitle.headline(page.title, page.url),
                                                spaceId = destination.spaceId,
                                                folderId = folderId,
                                                kind = kind,
                                            )
                                        }
                                    }
                                    if (save != null) failedSaves.remove(save)
                                    Haptics.perform(context, Haptics.Kind.CONFIRM)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    if (save != null) failedSaves.add(save, place)
                                    pinErrorRes = FriendlyError.messageRes(e)
                                }
                            }
                        },
                        onShare = { page -> shareUrl(context, page.url, page.title) },
                        onBookmark = { page ->
                            pages.session(page.id)?.let { card ->
                                card.viewModel.installBookmarks(liveBookmarkStore(context.applicationContext))
                                card.viewModel.beginBookmark()
                                // The page on screen hosts its own sheet.
                                if (card.id != session?.id) cardBookmarkSession = card
                            }
                        },
                        onSendToDevice = { page ->
                            sendTarget = page.url to PageTitle.headline(page.title, page.url)
                        },
                        onMenuShown = { cardMenuShown = it },
                        shortcuts = shortcutTargets,
                    )
                }
            }

            // Settings waits in the deck's top corner, once the deck has
            // landed: over cards still flying in it would sit on nothing.
            val deckSettled by remember { derivedStateOf { overviewReveal.value >= 0.99f } }
            if (onOpenSettings != null && deckSettled) {
                DockButton(
                    icon = Icons.Outlined.Settings,
                    description = stringResource(R.string.settings_title),
                    tint = LocalZenColors.current.ink,
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 8.dp, end = 16.dp)
                        .zIndex(4f)
                        .graphicsLayer { alpha = if (excludedCardId != null) 1f - newPageFade.value else 1f },
                )
            }
            // Inside a group its name and the way back stand there.
            if (BuildConfig.TEST_LABEL.isNotEmpty() && deckSettled && overviewGroupId == null) {
                TestLabelPill(
                    label = BuildConfig.TEST_LABEL,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        // Clear of the gear, however long the label is.
                        .padding(top = 8.dp, start = 16.dp, end = 16.dp + DockSide + 12.dp)
                        .zIndex(4f)
                        .graphicsLayer { alpha = if (excludedCardId != null) 1f - newPageFade.value else 1f },
                )
            }
        }

        // A card's menu stands out from everything behind it, the dock included.
        val cardMenuScrim by animateFloatAsState(
            targetValue = if (cardMenuShown) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "cardMenuScrim",
        )
        if (cardMenuScrim > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(5f)
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f * cardMenuScrim)),
            )
        }

        // A tap on the page while it lands takes it back.
        if (committingPull) {
            Box(
                Modifier
                    .fillMaxSize()
                    .zIndex(2.5f)
                    .pointerInput(Unit) { detectTapGestures { returnPage() } },
            )
        }

        // From home the dock comes in with the deck instead of standing there
        // from the first frame while the cards fade in under it.
        val dockFade = remember { Animatable(if (overviewControls) 1f else 0f) }
        LaunchedEffect(overviewControls) {
            dockFade.animateTo(if (overviewControls) 1f else 0f, tween(200))
        }
        // Standing in for the page's dock it is whole: the morph is what changes.
        // Under a search going down it is there from the start.
        val underSearch = excludedCardId != null && overviewControls
        // A split's bar sits in its pane, not here, and a pill has no dock:
        // beside those the dock only fades, in its own shape.
        val dockOnlyFades = activeSplitNow != null || pillPageId != null
        val dockAlpha = when {
            underSearch -> 1f
            !dockHandoff -> dockFade.value
            dockOnlyFades -> 1f - dockMorph.value
            else -> 1f
        }
        if (showOverview && dockAlpha > 0f) {
            OverviewDock(
                morph = if (dockHandoff && !dockOnlyFades) dockMorph.value else 0f,
                takesTaps = !dockHandoff,
                // The compact row has the address there.
                plusStays = !minimalPageBand || !compactChrome,
                pageCount = tabCount,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(if (underSearch) 1.5f else 3f)
                    .graphicsLayer { alpha = dockAlpha },
                onOpenHistory = {
                    archiveShowsVisits = false
                    historyVisible = true
                },
                onNewPage = { openNewPage() },
                // Tabs kept open are closed one by one.
                onArchiveLongPress = { if (pages.store.tabs().any { !it.staysOpen }) archiveMenuOpen = true },
                onLeave = {
                    when {
                        // The spaces lie behind the browser: the way out goes to them.
                        drawer != null -> drawer.open()
                        pages.active != null -> {
                            pages.leaveBrowser()
                            onDismiss()
                        }
                        // Over home nothing is open behind it, only the overview goes.
                        else -> fadeOverviewOut()
                    }
                },
                leavesToSpaces = drawer != null,
                archiveMenu = {
                    ZenMenu(expanded = archiveMenuOpen, onDismissRequest = { archiveMenuOpen = false }) {
                        ZenMenuGroup(index = 0, count = 1) {
                            ZenMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.kept_close_all),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    archiveMenuOpen = false
                                    confirmCloseAll = true
                                },
                                index = 0,
                                count = 1,
                                colors = zenMenuItemColors(textColor = MaterialTheme.colorScheme.error),
                            )
                        }
                    }
                },
            )
        }

        if (confirmCloseAll) {
            AlertDialog(
                onDismissRequest = { confirmCloseAll = false },
                title = { Text(stringResource(R.string.kept_close_all_title)) },
                text = {
                    Text(
                        stringResource(
                            if (openPages.any { it.staysOpen }) {
                                R.string.kept_close_all_message_kept_open
                            } else {
                                R.string.kept_close_all_message
                            },
                        ),
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmCloseAll = false
                            pages.closeAll()
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.kept_close_all), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmCloseAll = false }, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        }

        // Once the card is the page on screen, that page's own host has its
        // draft: only one sheet ever shows for it.
        cardBookmarkSession?.takeIf { it.id != session?.id }?.let { card ->
            val lock by PrivateTabLock.state.collectAsState()
            BrowserBookmarkSheetHost(card.viewModel, lock.isLocked(card.privateLockId))
            // Once its sheet is gone the card hands the host back: should the
            // page come on screen later, its own screen hosts the next one.
            LaunchedEffect(card) {
                card.viewModel.bookmarkDraft.dropWhile { it == null }.first { it == null }
                cardBookmarkSession = null
            }
        }

        sendTarget?.let { target ->
            SendToDeviceSheet(
                provider = sendTabProvider,
                url = target.first,
                title = target.second,
                onDismiss = { sendTarget = null },
                onSent = { sendTarget = null },
            )
        }

        pinErrorRes?.let { message ->
            AlertDialog(
                onDismissRequest = { pinErrorRes = null },
                title = { Text(stringResource(R.string.browser_pin_failed)) },
                text = { Text(stringResource(message)) },
                confirmButton = {
                    TextButton(onClick = { pinErrorRes = null }, shapes = ButtonDefaults.shapes()) {
                        Text(stringResource(R.string.common_done))
                    }
                },
            )
        }
    }

    if (historyVisible) {
        BrowserArchiveSheet(
            signedIn = signedIn,
            zenArchive = zenArchive,
            onOpenUrl = { url ->
                historyVisible = false
                openPageAddress(url)
            },
            onOpenClosed = { closed ->
                val reopened = reopenClosed(closed)
                historyVisible = false
                if (showOverview && reopened != null) closeOverview(reopened)
            },
            onOpenClosedGroup = { entry ->
                val reopened = reopenClosedGroup(entry)
                historyVisible = false
                if (showOverview && reopened != null) closeOverview(reopened)
            },
            onRestoreClosed = { entry ->
                // Out of the list first: a swipe may report itself twice.
                if (ClosedPages.remove(entry)) {
                    val group = entry.group
                    if (group != null) {
                        pages.store.addGroup(group.name, entry.pages.asReversed().map { it.address }, group.color)
                    } else {
                        pages.store.restoreTab(entry.pages[0])
                    }
                }
            },
            keptPageLifetime = keptPageLifetime,
            onSetKeptPageLifetime = onSetKeptPageLifetime,
            onClose = { historyVisible = false },
            startsWithHistory = archiveShowsVisits,
        )
    }

    if (downloadsVisible) {
        BrowserDownloadsScreen(
            onOpenPage = { url ->
                downloadsVisible = false
                openPageAddress(url)
            },
            onClose = { downloadsVisible = false },
        )
    }
}

/** A new page nothing has loaded in yet. */
/**
 * The bookmark store a page reads and writes: both sources, as the app has
 * them on. The page's Save tile and a link preview's Save use the same one.
 */
internal fun liveBookmarkStore(appContext: Context): BookmarkStore = object : BookmarkStore {
        override fun effectiveSources() = BookmarksSaving.effectiveSources(appContext)
        override fun isBookmarked(url: String) = BookmarksSaving.isBookmarked(appContext, url)
        override fun defaultDestination() = BookmarksSaving.defaultDestination(appContext)
        override fun destination(url: String, source: BookmarksSource) =
            BookmarksSaving.destination(appContext, url, source)
        override fun storedTitle(url: String, source: BookmarksSource) =
            BookmarksSaving.savedTitle(appContext, url, source)
        override fun trees() = BookmarksSaving.effectiveSources(appContext)
            .associateWith { BookmarksSaving.tree(appContext, it).orEmpty() }
        override suspend fun treesFetched(): Map<BookmarksSource, List<BookmarkNode>> =
            withContext(Dispatchers.IO) {
                val cached = BookmarksSaving.effectiveSources(appContext)
                    .associateWith { BookmarksSaving.tree(appContext, it) }
                    .mapValues { it.value.orEmpty() }
                // No cached Zen tree yet (Save before the bookmarks page was
                // ever opened): read the folders now, so the sheet offers the
                // account's places. A failed read keeps the root fallback.
                if (cached[BookmarksSource.ZEN]?.isEmpty() == true) {
                    runCatching { DesktopSync.current(appContext).fetchBookmarks() }.getOrNull()
                        ?.let { cached + (BookmarksSource.ZEN to it) }
                        ?: cached
                } else {
                    cached
                }
            }
        override suspend fun save(url: String, title: String, destination: BookmarkDestination) =
            BookmarksSaving.save(appContext, url, title, destination)
        override suspend fun move(
            url: String,
            title: String,
            from: BookmarkDestination,
            to: BookmarkDestination,
        ) = BookmarksSaving.move(appContext, url, title, from, to)
        override suspend fun confirmPlacement(
            url: String,
            title: String,
            destination: BookmarkDestination,
        ) = BookmarksSaving.confirmPlacement(appContext, url, destination)
        override suspend fun refresh() = BookmarksSaving.refresh(appContext)
        override fun errorText(error: Exception) =
            if (error is BookmarksReadOnlyException) {
                appContext.getString(R.string.bookmark_zen_read_only)
            } else {
                appContext.getString(FriendlyError.messageRes(error))
            }
    }

/** The bookmark sheet for a page's open draft: save or move, then close. */
@Composable
internal fun BrowserBookmarkSheetHost(viewModel: MiniBrowserViewModel, locked: Boolean = false) {
    val bookmarkDraft by viewModel.bookmarkDraft.collectAsState()
    var bookmarkSaving by remember { mutableStateOf(false) }
    var bookmarkError by remember { mutableStateOf<String?>(null) }
    val bookmarkScope = rememberCoroutineScope()
    // A private page that locks takes its sheet along, and a draft that is
    // ready only after the lock is dropped: its title stays under the cover.
    LaunchedEffect(locked, bookmarkDraft) {
        if (locked && bookmarkDraft != null) {
            bookmarkError = null
            viewModel.dismissBookmarkSheet()
        }
    }
    bookmarkDraft?.takeUnless { locked }?.let { open ->
        BookmarkSaveSheet(
            draft = open,
            isSaving = bookmarkSaving,
            error = bookmarkError,
            onDismiss = {
                if (!bookmarkSaving) {
                    bookmarkError = null
                    viewModel.dismissBookmarkSheet()
                }
            },
            onSave = { title, destination ->
                bookmarkSaving = true
                bookmarkError = null
                bookmarkScope.launch {
                    val failure = viewModel.commitBookmark(
                        open.copy(title = title, destination = destination),
                    )
                    bookmarkSaving = false
                    if (failure == null) {
                        viewModel.dismissBookmarkSheet()
                    } else {
                        bookmarkError = failure
                    }
                }
            },
        )
    }
}

private fun PageSession.isBlank(state: MiniBrowserViewModel.State): Boolean =
    startUrl.isEmpty() && state.currentUrl.isEmpty() && state.pageError == null

/** What a new private page shows until something loads in it. */
@Composable
private fun PrivatePageNote() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 160.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_incognito),
            contentDescription = null,
            tint = PrivateInk,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.browser_incognito_note),
            style = MaterialTheme.typography.titleLarge,
            color = PrivateInk,
        )
    }
}

/** The floating page's outline: rounded, and short of the strip under the page. */
/** The bottom [height] pixels of a box: a page's bar strip alone. */
private class BottomStrip(private val height: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(Rect(0f, (size.height - height).coerceAtLeast(0f), size.width, size.height))
}

private class PageCardClip(
    private val radius: Float,
    private val topRadius: Float,
    private val topCut: Float,
    private val bottomCut: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(
            RoundRect(
                left = 0f,
                top = topCut,
                right = size.width,
                bottom = size.height - bottomCut,
                topLeftCornerRadius = CornerRadius(topRadius),
                topRightCornerRadius = CornerRadius(topRadius),
                bottomRightCornerRadius = CornerRadius(radius),
                bottomLeftCornerRadius = CornerRadius(radius),
            ),
        )
}

/** The live page between full screen and its card, scaled about the bottom edge. */
private class PageCardPose(
    val x: Float,
    val y: Float,
    val scale: Float,
    val corner: Float,
    /** What is cut off the page's bottom: the bar's strip, or all a grid cell does not show. */
    val cut: Float,
)

private const val PullCommitPoint = 0.16f

/** What the keyboard can do in the link sheet: its one page is no tab. */
private val LinkSheetCommands = setOf(
    BrowserCommand.RELOAD, BrowserCommand.HARD_RELOAD, BrowserCommand.BACK, BrowserCommand.FORWARD,
    BrowserCommand.FIND, BrowserCommand.COPY_LINK, BrowserCommand.PRINT,
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun BrowserPageScreen(
    session: PageSession,
    pages: BrowserPages,
    /** Signed out the bar has no pin control. */
    signedIn: Boolean,
    /** The page itself is on screen, not covered by the tab overview. */
    pageVisible: Boolean,
    pageCount: Int,
    currentSpace: ZenSpaces.ZenSpace,
    allSpaces: List<ZenSpaces.ZenSpace>,
    browserRepository: BrowserRepository,
    forceDark: Boolean,
    onSetForceDark: (Boolean) -> Unit,
    forceDarkSchedule: ForceDarkSchedule,
    /** Minimal controls: the page keeps only the dock, with the rest in the menu. */
    minimalChrome: Boolean,
    /** Compact controls: one row with the address between the tabs and the menu. */
    compactChrome: Boolean,
    /**
     * A locked private page wears its cover: in front, and flying to or from
     * its card. Under the overview the deck's own card is the cover.
     */
    showsLockCover: Boolean,
    /** A long press on a link previews it; off falls back to the plain menu. */
    linkPreviews: Boolean,
    /** The essentials row of the search layer, resolved from its source. */
    essentials: List<SearchEssential>,
    /** The bar's opacity: it goes as the page becomes a card. */
    chromeAlpha: () -> Float,
    /** How far the bar, with the search on it, has gone down off the screen, 0 to 1. */
    chromeDrop: () -> Float,
    /** The opacity of everything under the bar, for a new page coming in over the overview. */
    groundAlpha: () -> Float,
    /** The page's color is there at once, with no blend from the page before. */
    colorArrives: Boolean,
    /** Where the live split is between the screen and its card, when in flight. */
    splitFlight: (() -> SplitFlight?)? = null,
    /** The split's safe-area strips and proportions for its flight and previews. */
    splitCardLayout: SplitCardLayout? = null,
    onSwipeStart: () -> Unit,
    /** Whether the pull took hold of the pill the bar shrinks into. */
    onPullStart: (Boolean) -> Unit,
    onPullChange: (Offset) -> Unit,
    /** Whether the page goes on to the tab switcher. */
    onPullEnd: (PagePullEnd) -> Boolean,
    onOpenOverview: () -> Unit,
    /** A page left without an address: the tab switcher over what is left. */
    onShowOverview: () -> Unit,
    /** A new page given up that was opened from the tab switcher. */
    onReturnToOverview: (PageSession) -> Unit,
    /** The downloads sheet, shown over the browser, not over a page. */
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    /** Opens the list of devices for a page: its address and title. */
    onSendToDevice: (String, String) -> Unit,
    onManageExtensions: () -> Unit,
    /** The way out of the browser; with the spaces behind it the page closes instead. */
    onLeave: () -> Unit,
    shortcuts: ShortcutTargets,
    /** The shortcuts are this page's, not the tab switcher's. */
    hasShortcuts: () -> Boolean,
    /** Brings back the tab closed last and puts it on screen; null without one. */
    onReopenClosed: () -> OpenPage?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    // The view whose window owns the IME.
    val hostView = LocalView.current
    // Hide through the window's inset controller while the address field still
    // holds the IME: the request must not wait for the composer to leave.
    fun hideAddressKeyboard() {
        context.activity()?.window?.let { window ->
            WindowCompat.getInsetsController(window, hostView)
                .hide(WindowInsetsCompat.Type.ime())
        }
    }
    // The spaces own Back while they are open: they close first.
    val drawerOpen = LocalSpacesDrawer.current?.isOpen == true
    val covered = pages.isCovered
    val openPages by pages.store.pages.collectAsState()
    val splits by pages.store.splits.collectAsState()
    val pendingSplitFirstId by pages.store.pendingSplitFirstId.collectAsState()
    val activeSplit = remember(splits, session.id) {
        splits.firstOrNull { it.firstId == session.id || it.secondId == session.id }
    }
    val activeTab = remember(openPages, splits, session.id) { pages.store.tabContaining(session.id) }
    val startingSplitId = pendingSplitFirstId?.takeIf { it == session.id && activeSplit == null }
    val splitShowing = activeSplit != null || startingSplitId != null
    val tabCount = remember(openPages, splits) { pages.store.tabs().size }
    val splitUi = rememberSplitUiState()
    val splitController = splitUi.controller
    // One controller serves every split in turn: each brings its own ratio,
    // set before anything below draws with it.
    remember(activeSplit?.id) { activeSplit?.let { splitController.reset(it.ratio) } }
    val reduceMotion = rememberReducedMotion()
    val screenDensity = LocalDensity.current.density
    val splitCornerDp = rememberDisplayCornerPx() / screenDensity.coerceAtLeast(0.01f)
    val splitStatusSideways = LocalWindowInfo.current.containerSize.let { it.width > it.height }
    val swapSurface = MaterialTheme.colorScheme.surface
    val splitFlightNow = splitFlight?.invoke()

    val viewModel = session.viewModel
    val pageView = session.pageView
    val blocker = session.blocker
    val scope = rememberCoroutineScope()
    // Locked: the card's cover stays on the page and only the dock is over it.
    val lock by PrivateTabLock.state.collectAsState()
    val locked = lock.isLocked(session.privateLockId)

    // A half that went to the background (its split ended or it was detached
    // into another one) was only ever pictured at half size. Once it lies
    // behind the browser as a whole page, take its picture again for the card.
    var previousSplits by remember { mutableStateOf(splits) }
    LaunchedEffect(splits) {
        val old = previousSplits
        if (old == splits) return@LaunchedEffect
        previousSplits = splits
        val left = pagesLeavingSplits(old, splits, pages.store.activeId.value)
        if (left.isEmpty()) return@LaunchedEffect
        scope.launch {
            delay(50)
            for (id in left) {
                if (pages.store.activeId.value == id) continue
                if (pages.store.splitContaining(id) != null) continue
                val member = pages.session(id) ?: continue
                if (member.isPrivate) continue
                // Let the page take the single-page size before its picture.
                repeat(4) { withFrameNanos { } }
                delay(180)
                if (pages.store.page(id) == null || pages.store.activeId.value == id ||
                    pages.store.splitContaining(id) != null
                ) continue
                if (member.pageView != null) pages.capture(member)
            }
        }
    }
    // On its way to its card the cover is a picture, not a button.
    val canUnlock by rememberUpdatedState(pageVisible)
    val unlockPage: () -> Unit = {
        context.fragmentActivity()?.takeIf { canUnlock }?.let { activity ->
            scope.launch { unlockFront(activity, pages, session) }
        }
    }
    val unlockPageFor: (PageSession) -> Unit = { target ->
        // TalkBack unlocks without a touch that would have moved to this half.
        if (pages.active !== target) pages.activate(target.id)
        context.fragmentActivity()?.let { activity ->
            scope.launch {
                // Coming to the front calls off any prompt, so this one waits.
                repeat(2) { withFrameNanos { } }
                if (canUnlock) unlockFront(activity, pages, target)
            }
        }
    }
    // Written by the finger in the event that moved it, so the page follows
    // the bar with no coroutine in between. The spring on release takes it
    // over from wherever the finger let go.
    val pageSwipe = remember { DragValue(0f) }
    var pageSwiping by remember { mutableStateOf(false) }
    /** Counts the page's slides: one that is no longer the latest finishes nothing. */
    val swipeCount = remember { intArrayOf(0) }
    /** The tab a slide is on its way to, and how far the page moves for it. */
    val slidingTo = remember { arrayOfNulls<Pair<String, Float>>(1) }
    /** A new page sliding in from the right, and how much of the way is left, 1 to 0. */
    val arrivingId = remember { arrayOfNulls<String>(1) }
    val arrivingWay = remember { DragValue(0f) }
    val shortcutQueue = remember { ShortcutQueue() }
    var findRequests by remember { mutableIntStateOf(0) }
    /** The bar coming in at its new place after a swipe, 0 to 1. */
    val barArrival = remember { DragValue(1f) }
    // A swipe or a pull has the finger. The address pill must not take the
    // release for a tap on itself: iOS guards its address button with the same
    // `swiping`/`pulling` flags.
    var barGesture by remember { mutableStateOf(false) }
    fun barGestureEnded() {
        // A beat later: the release still belongs to the gesture, not a tap.
        scope.launch {
            withFrameNanos { }
            withFrameNanos { }
            barGesture = false
        }
    }
    // The tab a swipe from or to a split just brought in: its live web views
    // change hosts and paint nothing for a frame or two, so the picture that
    // slid in stays 0.18 s over them, then fades out.
    var arrivedSplitSwipe by remember { mutableStateOf<OpenTab?>(null) }
    val arrivedSplitSwipeAlpha = remember { Animatable(1f) }
    var arrivedSplitSwipeJob by remember { mutableStateOf<Job?>(null) }
    fun holdSplitSwipe(pageId: String, fromPicker: Boolean = false) {
        val tab = pages.store.tabContaining(pageId) ?: return
        if (!(fromPicker || pages.store.activeSplit != null || tab.isSplit)) return
        if (!tab.pages.all { page -> pages.session(page.id)?.shot != null || page.isPrivate }) return
        arrivedSplitSwipeJob?.cancel()
        arrivedSplitSwipe = tab
        arrivedSplitSwipeJob = scope.launch {
            arrivedSplitSwipeAlpha.snapTo(1f)
            delay(180)
            arrivedSplitSwipeAlpha.animateTo(0f, tween(120))
            if (arrivedSplitSwipe?.id == tab.id) arrivedSplitSwipe = null
        }
    }
    // At the end of a swipe the plate already shows the new page's color.
    var colorJumps by remember { mutableStateOf(false) }
    val shownSession by rememberUpdatedState(session)
    var paneWidth by remember { mutableIntStateOf(0) }
    val pageGapPx = with(LocalDensity.current) { PageGap.toPx() }
    /** The link or image a long press is asking about. */
    var hitMenu by remember { mutableStateOf<BrowserHitMenu?>(null) }
    val desktopBrowser = LocalDesktopBrowser.current
    // One set for the screen: a page's file bridge and its download must match.
    val requests = rememberBrowserPageRequests(pages)
    // Keyed: a collector carried over to another page reads the old page's
    // state for its first frames, and the bar would show that page's colors.
    val state by key(session.id) { viewModel.state.collectAsState() }
    // This page's translation, as the menu and the download question show it.
    val translation by key(session.id) { session.translation.state.collectAsState() }
    val extensions by Extensions.installed.collectAsState()
    val runsExtensions = extensions.orEmpty().any { it.isOn }
    // The browser's downloads, not this page's: a popup that started a file
    // may be gone while the capsule still reports it here.
    val downloadTasks by BrowserDownloadCentre.tasks.collectAsState()

    // The Save tile's bookmarks: this screen holds the Context, the view model
    // holds the state. Any write in this process refreshes the tile.
    LaunchedEffect(viewModel) {
        val appContext = context.applicationContext
        viewModel.installBookmarks(liveBookmarkStore(appContext))
        BookmarksSaving.changes.collect { viewModel.refreshBookmarkState() }
    }

    // Scroll-driven bar: tucks away on the way down, returns on the way up.
    // Kept with the page it belongs to: another page has its full bar from its
    // first frame on, not only once an effect has caught up with the switch.
    var barHiddenOn by remember { mutableStateOf<String?>(null) }
    val barHidden = barHiddenOn == session.id
    val shownPageId by rememberUpdatedState(session.id)
    // Written on every scroll packet; a state write would recompose the screen.
    val scroll = remember { ScrollTracker() }

    // The bar's faint colour cast, read off the screen from the page's last
    // visible rows (see `BarGlow`). Every draw of the window pokes the
    // sampler; it reads at most every 250 ms and only while the bar shows.
    val barGlow = remember { BarGlow() }
    val glowSampler = remember { BarGlowSampler(barGlow) }
    LaunchedEffect(barGlow) { barGlow.run { withFrameNanos { it } } }
    DisposableEffect(hostView) {
        glowSampler.window = context.activity()?.window
        val listener = ViewTreeObserver.OnDrawListener { glowSampler.poke() }
        val observer = hostView.viewTreeObserver
        observer.addOnDrawListener(listener)
        onDispose {
            if (observer.isAlive) observer.removeOnDrawListener(listener)
            glowSampler.dispose()
        }
    }

    val onPageScroll: (Int, Boolean) -> Unit = { scrollY, userDriven ->
        val step = barScrollStep(
            delta = scrollY - scroll.lastY,
            scrollY = scrollY,
            downRun = scroll.downRun,
            userDriven = userDriven,
        )
        scroll.lastY = scrollY
        scroll.downRun = step.downRun
        when (step.decision) {
            BarScrollDecision.KEEP -> Unit
            BarScrollDecision.SHOW -> barHiddenOn = null
            BarScrollDecision.HIDE -> barHiddenOn = shownPageId
        }
    }

    // Another page came on screen: the chrome starts over for it.
    LaunchedEffect(session.id) {
        barHiddenOn = null
        scroll.downRun = 0
        scroll.lastY = 0
    }

    val blockingSettings by ContentBlocking.settings.collectAsState()
    val consentBundle = remember { ContentBlocking.consentScript(context) }
    val focusRequester = remember { FocusRequester() }

    // A new document, a failed load or a notice all mean the chrome must come
    // back: the scroll-driven hide only ever belongs to a page that scrolls.
    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            barHiddenOn = null
            scroll.downRun = 0
        }
    }

    DisposableEffect(session.id) {
        onDispose { viewModel.commitPendingPinSave() }
    }

    // A new page goes straight into the address field.
    // Under the link sheet it waits for the sheet to go.
    LaunchedEffect(session.id, covered) {
        // Not a locked private one: it has no address bar until it is open.
        if (session.opensWithSearch && !locked && !covered) {
            session.opensWithSearch = false
            viewModel.beginAddressEdit()
        }
    }

    // The page in front just locked: nothing of it may stay above its cover.
    // The menu folds, an address edit ends and a link's preview goes.
    LaunchedEffect(locked) {
        if (!locked) return@LaunchedEffect
        viewModel.collapseMenu()
        if (viewModel.state.value.isAddressFocused) {
            viewModel.endAddressEdit()
            focusManager.clearFocus()
        }
        if (viewModel.state.value.findVisible) viewModel.closeFind()
        hitMenu = null
        pages.endPeek()
        // The page under the cover lets go of the keyboard it may have had.
        session.pageView?.clearFocus()
        focusManager.clearFocus(force = true)
        // A video in full screen sits above the whole browser: it goes.
        requests.exitFullscreen()
        // The dock stays over the cover, however far the page was scrolled.
        barHiddenOn = null
    }

    // A translation that could not happen says why once, then the menu goes
    // back to its plain label so the next tap can try again.
    LaunchedEffect(translation) {
        val failed = translation as? PageTranslationState.Failed ?: return@LaunchedEffect
        showTranslationFailure(context, failed.reason)
        session.translation.clearFailure()
    }

    // The composer is only composed while the address is being edited, so the
    // focus request has to wait for it: a request made before the field exists
    // is an unattached FocusRequester and leaves the bar dead under the finger.
    LaunchedEffect(state.isAddressFocused, session.holdsSearch, covered) {
        if (state.isAddressFocused && !session.holdsSearch && !covered) {
            focusRequester.requestFocus()
        }
    }

    /** The empty new page a shortcut is leaving for another tab. */
    val emptyPageLeaves = remember { arrayOfNulls<String>(1) }

    /** The field sent this page somewhere: it is no blank new page any more. */
    var addressSubmitted by remember(session.id) { mutableStateOf(false) }

    /**
     * A new page nothing was typed into ends when its edit ends: a blank tab is
     * never left behind. What was there before comes back, the page or the tab
     * switcher; a page that loaded stays as it is.
     */
    fun closeIfStillEmpty() {
        // A shortcut is on its way to another tab and takes this one away itself.
        if (emptyPageLeaves[0] == session.id) return
        val previous = pages.store.neighbours().first
        when (
            AddressEditExit.of(
                submitted = addressSubmitted,
                loaded = state.currentUrl.isNotEmpty() || session.startUrl.isNotEmpty(),
                previousExists = previous != null,
                fromTabSwitcher = session.openedFromTabSwitcher,
            )
        ) {
            AddressEditExit.KEEP_PAGE -> Unit
            AddressEditExit.SHOW_TAB_SWITCHER -> if (previous != null) {
                onReturnToOverview(session)
            } else {
                pages.discard(session.id)
                onShowOverview()
            }
            AddressEditExit.REACTIVATE_PREVIOUS -> scope.launch {
                // The way back runs the way it came: the page before slides in, live.
                pages.prepareNeighbours()
                pageSwipe.animateTo(paneWidth + pageGapPx, tween(300, easing = FastOutSlowInEasing))
                colorJumps = true
                // The page that slid in stays; closing alone would pick by list.
                previous?.let {
                    pages.activate(it.id)
                    holdSplitSwipe(it.id)
                }
                pages.discard(session.id)
                pageSwipe.snap(0f)
                withFrameNanos { }
                withFrameNanos { }
                colorJumps = false
            }
        }
    }

    val essentialsState by SearchEssentialsStore.state.collectAsState()
    val effectiveUrl = state.failedUrl.takeIf { state.pageError != null && it.isNotEmpty() }
        ?: pageView?.url
        ?: state.currentUrl.ifEmpty { session.startUrl }

    /** The share sheet offers "Send to Device", and so does the page menu for who put it there. */
    val canSendToDevice = SendToDeviceMenu.isVisible(
        signedIn = signedIn,
        isPrivate = session.isPrivate,
        url = effectiveUrl,
        browser = desktopBrowser,
    )

    // "Translate page" needs a web document to read: an empty new tab has
    // nothing to translate, and neither has a failed load, whose error panel
    // stands where no page is. The row stays while a translation is under way
    // or done, so "Show original" is always there to put the page back.
    val canTranslatePage = translation.isBusy ||
        translation is PageTranslationState.Translated ||
        (state.pageError == null && effectiveUrl.isNotEmpty() && effectiveUrl != "about:blank")

    /** One path for typed text, a tapped suggestion and a suggestion search. */
    fun openAddressTarget(target: String) {
        // A submit that comes in while the given-up page goes back to the
        // tab switcher: the page is about to be discarded.
        if (target.isEmpty() || session.leavingForTabSwitcher) return
        if (loadsInPage(target)) {
            pageView?.let { view ->
                AppLoadClock.mark(view)
                view.loadUrl(target)
            }
        } else if (!openURLExternally(context, Uri.parse(target))) {
            // An address that names another app's scheme never reaches the
            // page.
            viewModel.onLinkUnavailable()
        }
    }


    fun finishAddressEdit() {
        // Back to the tab switcher the search stays whole: it goes down with
        // the keyboard, and the page ends with it.
        val exit = AddressEditExit.of(
            submitted = addressSubmitted,
            loaded = state.currentUrl.isNotEmpty() || session.startUrl.isNotEmpty(),
            previousExists = true,
            fromTabSwitcher = session.openedFromTabSwitcher,
        )
        if (exit == AddressEditExit.SHOW_TAB_SWITCHER && pages.store.neighbours().first != null) {
            hideAddressKeyboard()
            onReturnToOverview(session)
            return
        }
        focusManager.clearFocus()
        keyboardController?.hide()
        viewModel.endAddressEdit()
    }

    /** The composer's Cancel, and Escape in it. */
    fun cancelAddressEdit() {
        if (splitUi.searchingForSplit) splitUi.searchingForSplit = false
        AddressEditClose.run(
            hideKeyboard = ::hideAddressKeyboard,
            then = ::finishAddressEdit,
        )
    }

    // The edit ended, however it ended: a tap on the page, Cancel, Back or the
    // keyboard going away. A new page nothing was typed into ends with it.
    // Only an edit that started here ends one; the first frame is not an edit.
    var editedAddress by remember { mutableStateOf(false) }
    LaunchedEffect(state.isAddressFocused) {
        if (state.isAddressFocused) {
            editedAddress = true
        } else if (editedAddress) {
            editedAddress = false
            if (splitUi.searchingForSplit) splitUi.searchingForSplit = false
            closeIfStillEmpty()
        }
    }

    // A picture is being picked for the search: the keyboard is away for the
    // picker, and the edit goes on behind it.
    var pickingImage by remember(session.id) { mutableStateOf(false) }
    val pickImage = rememberImageSearchPicker { outcome ->
        if (!pickingImage) return@rememberImageSearchPicker
        pickingImage = false
        val engine = ImageSearchEngine.offered(context)
        val view = pageView as? BrowserPageView
        if (outcome is ImageSearchOutcome.Picked && engine != null && view != null) {
            viewModel.submitImage()
            addressSubmitted = true
            AppLoadClock.mark(view)
            view.searchImage(ImageSearch(engine, outcome.jpeg))
            finishAddressEdit()
            return@rememberImageSearchPicker
        }
        // Given up: the field and its keyboard are back as they were.
        focusRequester.requestFocus()
        keyboardController?.show()
        when (outcome) {
            ImageSearchOutcome.Failed -> viewModel.onImageUnusable()
            ImageSearchOutcome.CameraOff -> viewModel.onImageCameraOff()
            else -> Unit
        }
    }
    // The edit ended while a picture was still being read: it comes too late.
    LaunchedEffect(state.isAddressFocused) {
        if (!state.isAddressFocused) pickingImage = false
    }
    // Read as the field opens: the settings are never changed under it.
    val offersImageSearch = remember(state.isAddressFocused) { ImageSearchEngine.offered(context) != null }

    // The keys go down before the field lets go, as on Back: the edit ends with
    // them, so an empty new page does not stay behind a dismissed keyboard.
    // Only a keyboard that was up counts, or the field would end the moment it
    // opens, before the keys have risen.
    // Told as they set off, not once they are gone: what the edit's end brings
    // moves with them.
    val imeVisible = WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) > 0
    var imeWasUp by remember { mutableStateOf(false) }
    LaunchedEffect(state.isAddressFocused, imeVisible, covered) {
        // The link sheet took the keys: the search goes on once it is gone.
        if (!state.isAddressFocused || covered) {
            imeWasUp = false
            return@LaunchedEffect
        }
        if (pickingImage) {
            imeWasUp = false
            return@LaunchedEffect
        }
        if (imeVisible) {
            imeWasUp = true
        } else if (imeWasUp) {
            imeWasUp = false
            finishAddressEdit()
        }
    }

    fun splitMorphSpec(): androidx.compose.animation.core.AnimationSpec<Float> =
        if (reduceMotion) {
            tween<Float>(durationMillis = 160, easing = EaseOut)
        } else {
            tween<Float>(durationMillis = 320, easing = EaseInOut)
        }

    /** Leaves the split picker without changing the page on screen. */
    fun cancelSplitPicker() {
        splitUi.morphEpoch += 1
        splitUi.morphPane = null
        splitUi.morphProgress = 0f
        splitUi.searchingForSplit = false
        pages.cancelSplitSetup()
        splitController.reset(0.5f)
    }

    /** Grows one pane into the whole page, then changes the store once it arrives. */
    fun startExitMorph(remaining: SplitPane, from: Float = 0f, finish: () -> Unit) {
        splitUi.swapEpoch += 1
        splitUi.swapSnapshot = null
        splitUi.swapSlide = 0f
        splitUi.morphEpoch += 1
        val epoch = splitUi.morphEpoch
        splitUi.morphPane = remaining
        splitUi.morphProgress = from
        scope.launch {
            animate(
                initialValue = from,
                targetValue = 1f,
                animationSpec = splitMorphSpec(),
            ) { value, _ ->
                if (splitUi.morphEpoch == epoch) splitUi.morphProgress = value
            }
            if (splitUi.morphEpoch == epoch && splitUi.morphProgress >= 0.999f) {
                finish()
                splitUi.morphPane = null
                splitUi.morphProgress = 0f
            }
        }
    }

    /** The picker was closed or pulled shut: its page grows back into the whole screen over it. */
    fun closeSplitPicker() {
        // Already on its way.
        if (splitUi.morphPane != null && splitUi.pickerClosingEpoch == splitUi.morphEpoch) return
        splitUi.searchingForSplit = false
        startExitMorph(SplitPane.FIRST, from = if (splitUi.morphPane == SplitPane.FIRST) splitUi.morphProgress else 0f) {
            pages.cancelSplitSetup()
            splitController.reset(0.5f)
        }
        splitUi.pickerClosingEpoch = splitUi.morphEpoch
    }

    /** The page grows whole again while it is pulled up from the picker, or goes back beside it. */
    fun morphPulledPage(grows: Boolean) {
        val from = if (splitUi.morphPane == SplitPane.FIRST) splitUi.morphProgress else 0f
        splitUi.morphEpoch += 1
        val epoch = splitUi.morphEpoch
        splitUi.pickerPullEpoch = epoch
        splitUi.morphPane = SplitPane.FIRST
        splitUi.morphProgress = from
        scope.launch {
            animate(from, if (grows) 1f else 0f, animationSpec = splitMorphSpec()) { value, _ ->
                if (splitUi.morphEpoch == epoch) splitUi.morphProgress = value
            }
            if (!grows && splitUi.morphEpoch == epoch) {
                splitUi.morphPane = null
                splitUi.morphProgress = 0f
            }
        }
    }

    // On to another tab before the picker's page had grown whole: that tab
    // must not take over its half-grown stage, nor have its own ratio reset.
    LaunchedEffect(pendingSplitFirstId) {
        if (pendingSplitFirstId != null || splitUi.morphPane == null) return@LaunchedEffect
        if (splitUi.morphEpoch != splitUi.pickerClosingEpoch && splitUi.morphEpoch != splitUi.pickerPullEpoch) {
            return@LaunchedEffect
        }
        splitUi.morphEpoch += 1
        splitUi.morphPane = null
        splitUi.morphProgress = 0f
    }

    /** Pulled on to the tab switcher: the picker ends, and the whole page gets its card's picture. */
    fun endPulledPicker() {
        closeSplitPicker()
        scope.launch {
            snapshotFlow { splitUi.morphPane }.first { it == null }
            delay(250)
            if (pages.store.splitContaining(session.id) == null) pages.capture(session)
        }
    }

    /**
     * Starts a split from the active page: the page shrinks into the first
     * pane while the picker is uncovered in the second.
     */
    fun beginSplitSetup() {
        val page = pages.store.page(session.id) ?: return
        if (pages.store.splitContaining(page.id) != null || pages.store.isSettingUpSplit || splitUi.morphPane != null) return
        viewModel.collapseMenu()
        splitController.reset(0.5f)
        splitUi.morphEpoch += 1
        val epoch = splitUi.morphEpoch
        splitUi.searchingForSplit = false
        splitUi.morphPane = SplitPane.FIRST
        splitUi.morphProgress = 1f
        pages.beginSplitSetup(page.id)
        scope.launch {
            withFrameNanos { }
            if (
                splitUi.morphEpoch != epoch ||
                pages.store.pendingSplitFirstId.value != page.id ||
                splitUi.morphPane != SplitPane.FIRST
            ) {
                return@launch
            }
            animate(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = splitMorphSpec(),
            ) { value, _ ->
                if (splitUi.morphEpoch == epoch) splitUi.morphProgress = value
            }
            if (splitUi.morphEpoch == epoch && splitUi.morphProgress <= 0.001f) {
                splitUi.morphPane = null
                splitUi.morphProgress = 0f
            }
        }
    }

    /** Finishes the picker with an existing open page as the second pane. */
    fun completeSplit(pageId: String) {
        val firstId = pages.store.pendingSplitFirstId.value ?: return
        if (firstId == pageId) {
            cancelSplitPicker()
            return
        }
        val split = pages.makeSplit(firstId, pageId)
        if (split != null) {
            splitUi.morphEpoch += 1
            splitUi.morphPane = null
            splitUi.morphProgress = 0f
            splitUi.searchingForSplit = false
            splitController.reset(split.ratio)
        } else {
            cancelSplitPicker()
        }
    }

    /** Finishes the picker with an address typed into its search editor. */
    fun completeSplitWithUrl(url: String) {
        if (url.isEmpty()) return
        val firstId = pages.store.pendingSplitFirstId.value ?: return
        val split = pages.makeSplit(firstId, adding = url)
        if (split != null) {
            splitUi.morphEpoch += 1
            splitUi.morphPane = null
            splitUi.morphProgress = 0f
            splitUi.searchingForSplit = false
            splitController.reset(split.ratio)
        } else {
            cancelSplitPicker()
        }
    }

    /** Ends the picker's search editor; a target fills the second half, none returns to the picker. */
    fun finishSplitSearch(url: String?) {
        splitUi.searchingForSplit = false
        finishAddressEdit()
        if (!url.isNullOrEmpty()) completeSplitWithUrl(url)
    }

    // Back handling. A split search returns to the picker, and Back on the
    // picker returns to the single page; then the spaces close first, while
    // they are open the system back belongs to them, not to the page.
    BackHandler(enabled = !drawerOpen) {
        when {
            splitUi.searchingForSplit && state.isAddressFocused -> finishSplitSearch(null)
            startingSplitId != null && !state.isAddressFocused -> closeSplitPicker()
            state.findVisible -> viewModel.closeFind()
            // The menu sits over everything, the reader too: it closes first.
            // Site Settings and Extensions are pages inside the menu: back
            // returns to the menu's own page, not out of the browser.
            state.menuPage != MiniBrowserViewModel.State.MenuPage.MAIN -> viewModel.backToMenu()
            state.menuExpanded -> viewModel.collapseMenu()
            state.readerArticle != null -> viewModel.closeReader()
            else -> when (viewModel.onBackPressed(pageView?.canGoBack() == true || state.errorCoversPage)) {
                MiniBrowserViewModel.BackAction.Handled -> Unit
                // The edit ended: a new page nothing was typed into ends with
                // it (see the effect below).
                MiniBrowserViewModel.BackAction.ClearAddressFocus -> focusManager.clearFocus()
                MiniBrowserViewModel.BackAction.GoBack -> goBackPastError(pageView, state, viewModel)
                MiniBrowserViewModel.BackAction.Dismiss ->
                    // A page a link opened ends, and its opener comes back.
                    if (pages.canReturnToOpener(session.id)) pages.close(session.id) else onLeave()
            }
        }
    }

    /** A touch in a split pane makes that half active and trades the bars. */
    fun activateSplitHalf(pageId: String) {
        if (pages.active?.id == pageId) return
        val page = pages.store.page(pageId) ?: return
        if (pages.store.splitContaining(pageId) == null) return
        splitUi.frontBarSlot = 1 - splitUi.frontBarSlot
        if (viewModel.state.value.isAddressFocused) {
            viewModel.endAddressEdit()
            focusManager.clearFocus()
            hideAddressKeyboard()
        }
        pages.activate(page.id)
    }

    fun equalizeSplit() {
        val split = activeSplit ?: return
        if (splitUi.morphPane != null) return
        val epoch = splitController.freezeContent(0.5f)
        val start = splitController.shownRatio
        splitController.beginShownRatioSettle(0.5f)
        scope.launch {
            val spec = if (reduceMotion) {
                tween<Float>(durationMillis = 150, easing = EaseOut)
            } else {
                spring(dampingRatio = 0.82f, stiffness = springStiffness(0.3))
            }
            try {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = spec,
                ) { t, _ ->
                    splitController.setShownRatio(start + (0.5f - start) * t)
                }
            } finally {
                splitController.endShownRatioSettle()
                splitController.endContentFreeze(epoch)
            }
        }
        pages.setSplitRatio(0.5f, split.id)
    }

    /** Separates the split from the menu. */
    fun separateSplit() {
        val split = activeSplit ?: return
        val activeId = pages.active?.id ?: return
        if (splitUi.morphPane != null) {
            splitController.finishClosing()
            return
        }
        val side = split.sideOf(activeId) ?: return
        startExitMorph(side) {
            pages.separateSplit(split.id)
            splitController.finishClosing()
        }
    }

    /** The squeezed pane slides shut; the other grows into the whole screen. */
    fun pullSplitPaneShut(pageId: String, closes: Boolean = SplitStyle.pullShutCloses) {
        val split = activeSplit
        val squeezed = split?.sideOf(pageId)
        if (split == null || squeezed == null || splitUi.morphPane != null) {
            splitController.finishClosing()
            return
        }
        val remaining = if (squeezed == SplitPane.FIRST) SplitPane.SECOND else SplitPane.FIRST
        if (pages.active?.id == pageId) {
            splitUi.frontBarSlot = 1 - splitUi.frontBarSlot
            pages.activate(split.pageId(remaining))
        }
        startExitMorph(remaining) {
            if (closes) {
                pages.closeSplitPane(pageId)
            } else {
                pages.separateSplit(split.id)
            }
            splitController.finishClosing()
        }
    }

    /** Draws a page's live view into a picture for the swap leap. */
    fun swapImageOf(session: PageSession, maxWidth: Float = 720f): ImageBitmap? {
        val view = session.pageView ?: return null
        val width = view.width
        val height = view.height
        if (width <= 0 || height <= 0) return null
        val scale = minOf(1f, maxWidth / width)
        val picture = view.picture(
            (width * scale).toInt().coerceAtLeast(1),
            (height * scale).toInt().coerceAtLeast(1),
        ) ?: return null
        return picture.onWhite().asImageBitmap()
    }

    fun viewRectDp(view: PageView): Rect {
        val loc = IntArray(2)
        view.getLocationInWindow(loc)
        val d = screenDensity.coerceAtLeast(0.01f)
        return Rect(
            loc[0] / d,
            loc[1] / d,
            (loc[0] + view.width) / d,
            (loc[1] + view.height) / d,
        )
    }

    /**
     * Swaps the halves. The old pages are pictured where they stand, the live
     * pages swap unseen underneath, then the pictures leap over each other to
     * their new panes while the live pages stay ready underneath. Pages behind
     * a lock, in the reader or showing an error swap without pictures, as
     * their web view shows something else.
     */
    fun swapSplit() {
        val split = activeSplit ?: return
        if (splitUi.morphPane != null || splitUi.swapSnapshot != null) return
        val firstId = split.firstId
        val secondId = split.secondId
        val firstSession = pages.session(firstId)
        val secondSession = pages.session(secondId)
        fun canPicture(target: PageSession?): Boolean {
            if (target?.pageView == null) return false
            val targetState = target.viewModel.state.value
            return targetState.readerArticle == null &&
                targetState.pageError == null &&
                !PrivateTabLock.state.value.isLocked(target.privateLockId)
        }
        if (!canPicture(firstSession) || !canPicture(secondSession)) {
            pages.swapSplit(split.id)
            return
        }
        val firstView = firstSession!!.pageView!!
        val secondView = secondSession!!.pageView!!
        val firstImage = swapImageOf(firstSession)
        val secondImage = swapImageOf(secondSession)
        if (firstImage == null && secondImage == null) {
            pages.swapSplit(split.id)
            return
        }
        fun colorOf(target: PageSession): Color {
            val targetState = target.viewModel.state.value
            return targetState.siteThemeColor.takeIf { targetState.pageError == null }
                ?: if (target.isPrivate) PrivatePageDark else swapSurface
        }
        val firstScroll = firstView.pageScrollY / screenDensity.coerceAtLeast(0.01f)
        val secondScroll = secondView.pageScrollY / screenDensity.coerceAtLeast(0.01f)
        val firstFrom = viewRectDp(firstView)
        val secondFrom = viewRectDp(secondView)
        val leaper = split.sideOf(pages.active?.id ?: "") ?: SplitPane.FIRST
        val reduce = reduceMotion
        splitUi.swapEpoch += 1
        val epoch = splitUi.swapEpoch
        splitUi.swapSnapshot = SplitSwapSnapshot(
            splitId = split.id,
            first = SplitSwapPicture(
                image = firstImage,
                color = colorOf(firstSession),
                from = firstFrom,
                to = firstFrom,
                shift = firstScroll,
            ),
            second = SplitSwapPicture(
                image = secondImage,
                color = colorOf(secondSession),
                from = secondFrom,
                to = secondFrom,
                shift = secondScroll,
            ),
            leaper = leaper,
            fadesOnly = reduce,
        )
        splitUi.swapSlide = 0f
        // The live pages change places unseen underneath the pictures.
        pages.swapSplit(split.id)
        scope.launch {
            // The panes have their new size and places a couple of frames on.
            withFrameNanos { }
            withFrameNanos { }
            if (splitUi.swapEpoch != epoch) return@launch
            fun landed(picture: SplitSwapPicture, view: PageView?, oldScroll: Float): SplitSwapPicture {
                if (view == null) return picture
                return picture.copy(
                    to = viewRectDp(view),
                    shift = oldScroll - view.pageScrollY / screenDensity.coerceAtLeast(0.01f),
                )
            }
            val current = splitUi.swapSnapshot ?: return@launch
            val firstAfter = pages.session(firstId)?.pageView
            val secondAfter = pages.session(secondId)?.pageView
            val updated = current.copy(
                first = landed(current.first, firstAfter, firstScroll),
                second = landed(current.second, secondAfter, secondScroll),
            )
            splitUi.swapSnapshot = updated
            // A page laid out at another height may show a new picture in the
            // pane it arrives in; it fades in over the old one in flight.
            if (!updated.fadesOnly) {
                // A new pane layout that keeps the same size does not lay the
                // page out anew: the old picture already is what the new pane
                // shows, so no second picture is taken (and no main-thread
                // draw stalls the leap). Only another size in the air
                // needs the settled picture from the new pane.
                fun needsSettled(picture: SplitSwapPicture): Boolean =
                    kotlin.math.abs(picture.to.width - picture.from.width) > 2f ||
                        kotlin.math.abs(picture.to.height - picture.from.height) > 6f
                val needFirst = needsSettled(updated.first) && firstAfter != null
                val needSecond = needsSettled(updated.second) && secondAfter != null
                if (needFirst || needSecond) {
                    launch {
                        delay(70)
                        if (splitUi.swapEpoch != epoch || splitUi.swapSnapshot == null) return@launch
                        val settledFirst = if (needFirst) {
                            firstAfter?.let { view ->
                                pages.session(firstId)?.takeIf { it.pageView === view }
                                    ?.let { swapImageOf(it, maxWidth = 360f) }
                            }
                        } else {
                            null
                        }
                        val settledSecond = if (needSecond) {
                            secondAfter?.let { view ->
                                pages.session(secondId)?.takeIf { it.pageView === view }
                                    ?.let { swapImageOf(it, maxWidth = 360f) }
                            }
                        } else {
                            null
                        }
                        if (splitUi.swapEpoch == epoch && splitUi.swapSnapshot != null &&
                            (settledFirst != null || settledSecond != null)
                        ) {
                            val flying = splitUi.swapSnapshot!!
                            splitUi.swapSnapshot = flying.copy(
                                first = flying.first.copy(settled = settledFirst),
                                second = flying.second.copy(settled = settledSecond),
                            )
                        }
                    }
                }
            }
            if (splitUi.swapEpoch != epoch) return@launch
            val snapshot = splitUi.swapSnapshot ?: return@launch
            animateSplitSwapFlight(
                snapshot = snapshot,
                onProgress = { if (splitUi.swapEpoch == epoch) splitUi.swapSlide = it },
                onTouchdown = {
                    if (splitUi.swapEpoch == epoch && splitUi.swapSnapshot != null) {
                        splitController.haptic(SplitHaptic.SOFT)
                    }
                },
                reduceMotion = reduce,
            )
            if (splitUi.swapEpoch == epoch) {
                splitUi.swapSnapshot = null
                splitUi.swapSlide = 0f
            }
        }
    }

    /**
     * Reload the page, remembering where the reader was: the reloaded document
     * may otherwise land somewhere else. The bar's button and a page pull share
     * this path, and a fresh load takes the error panel away with it.
     *
     * [bypassCache] is the long press' Hard Reload: this one load skips the
     * cache, so the document and its files come from the network. Cookies and
     * the page's storage are untouched.
     */
    fun reloadPage(bypassCache: Boolean = false, target: PageSession = session) {
        target.pageView?.let { view ->
            target.reloadScroll = view.pageScrollY
            if (bypassCache) view.reloadFresh() else view.reload()
        }
    }

    // A private page is dark, whatever the system says.
    val defaultSurface = if (session.isPrivate) PrivatePageDark else MaterialTheme.colorScheme.surface
    // The error panel sits on the surface color. The failed load leaves the
    // previous page's color behind, so the bar ignores it while it shows.
    val targetBg = state.siteThemeColor.takeIf { state.pageError == null } ?: defaultSurface
    val animatedBgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = if (colorJumps || colorArrives) snap() else tween(300),
        label = "browserThemeColor",
    )
    // The animation answers a frame late, and a page switch has no frame to
    // spare: the plate would go back to the old page's color for a moment.
    val shownBgColor = if (colorJumps || colorArrives) targetBg else animatedBgColor

    // A loaded page steps back behind the address sheet while the address is
    // edited: a dimmed card with round corners, the tab switcher's fog behind
    // it. A new page has nothing to step back, so it stays put.
    val pageRecedes = state.isAddressFocused && state.readerArticle == null &&
        !session.isBlank(state)
    val recede by animateFloatAsState(
        targetValue = if (pageRecedes && !splitShowing) 1f else 0f,
        animationSpec = tween(if (rememberReducedMotion()) 0 else BarMorphMs),
        label = "pageRecede",
    )
    // A new page has nothing loaded in it yet: it wears the tab switcher's fog
    // instead of a blank white sheet, until something loads in it. A private
    // page keeps its own dark look.
    val showsEmptyPage = !session.isPrivate && !session.openedAsPopup && session.isBlank(state)

    // Minimal controls drop the page's upper row: only the dock stays. The
    // standalone browser ends on its Close and has no menu to hold the row, so
    // the setting is ignored there. An empty new tab keeps the bar, and while
    // the address is edited the composer takes the upper slot as always.
    // A locked private page shows only the dock too: nothing of its address.
    // Compact controls drop it the same way: their address stands in the dock.
    val singleIsCompact = compactChrome && LocalSpacesDrawer.current != null &&
        !pages.isLinkSheet && effectiveUrl.isNotEmpty()
    val singleHidesTopBar = locked || (
        (minimalChrome || singleIsCompact) &&
            (LocalSpacesDrawer.current != null || pages.isLinkSheet) &&
            effectiveUrl.isNotEmpty() &&
            !state.isAddressFocused
        )
    // A split always has its address bar, in the dock's middle.
    val hidesTopBar = singleHidesTopBar && activeSplit == null
    val compactBar = singleIsCompact && activeSplit == null

    // The bar stays put while a sheet, a reader, the find bar or a banner is up.
    // A long-pressed link's card takes the screen: the bar folds away while
    // the card grows, and comes back when it goes.
    val linkPeekShowing = pages.peek != null && pages.peekOrigin is PeekOrigin.Link
    val barVisible = !linkPeekShowing && (
        !barHidden ||
            state.isAddressFocused ||
            state.menuExpanded ||
            state.showPinBanner ||
            state.notice != null ||
            downloadTasks.isNotEmpty() ||
            state.findVisible ||
            state.readerArticle != null ||
            state.pageError != null
        )

    // Scrolled away in standard and compact mode the bar does not leave: it shrinks into
    // the pill (see `MiniBrowserBar`'s `minimized`). Minimal mode, the find
    // bar and a link's peek card still put it away outright.
    val barMinimized = !barVisible && !linkPeekShowing && (!hidesTopBar || compactBar) &&
        !state.findVisible && effectiveUrl.isNotEmpty()
    val chromeShown = barVisible || barMinimized
    // 0 with a split's full bar, 1 with its pill: the bar's own spring, so the
    // gap under the bar and the pane's page room move with the bar itself.
    val splitBarMini by animateFloatAsState(
        targetValue = if (barMinimized) 1f else 0f,
        animationSpec = if (rememberReducedMotion()) snap() else MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "splitBarMini",
    )

    // The page right above the bar is read while it is the page: not while
    // the bar is away, nor under the menu's scrim or the receded address
    // card, and not in a split (each pane reads its own, `SplitPaneGround`). A private
    // page's pixels never reach the bar.
    val glowReads = pageVisible && chromeShown && !splitShowing && !session.isPrivate &&
        !state.menuExpanded && !state.isAddressFocused
    LaunchedEffect(glowReads, session.isPrivate, splitShowing) {
        glowSampler.enabled = glowReads
        if (session.isPrivate || splitShowing) barGlow.set(null)
    }

    // The page's color as-is, so the browser starts on the app's paper; the
    // plates that sit on it are nudged a touch for contrast.
    val barColor = shownBgColor.nudgedForBar()
    // Whether the page under the status bar is dark, which is what decides the
    // status bar's own glyphs: they sit on the page, not on the chrome.
    val pageIsDark = barColor.luminance() < 0.5f
    // A split in portrait puts the upper (first) pane under the status bar,
    // whichever half is active, so its page decides the glyphs. Sideways an
    // iPhone hides the status bar; where there is one the active half decides.
    val statusFirstId = when {
        !splitShowing -> null
        startingSplitId != null -> startingSplitId
        else -> activeSplit?.firstId
    }
    val statusUpperSession = remember(statusFirstId) { statusFirstId?.let { pages.session(it) } }
    val statusUpperState = statusUpperSession?.viewModel?.state?.collectAsState()?.value
    val statusSurface = MaterialTheme.colorScheme.surface
    val splitStatusPageIsDark = if (
        splitShowing && statusUpperState != null && statusUpperSession != null && !splitStatusSideways
    ) {
        var upper = statusUpperState.siteThemeColor
        if (statusUpperState.pageError != null) upper = null
        val surface = if (statusUpperSession.isPrivate) PrivatePageDark else statusSurface
        (upper ?: surface).nudgedForBar().luminance() < 0.5f
    } else {
        pageIsDark
    }

    // The floating chrome wears the app's own scheme, not the page's. iOS gives
    // it the environment's scheme (`MiniBrowserView.swift`: `.environment(
    // \.colorScheme, privateChrome ? .dark : scheme)`), and only the sheet's
    // presentation background follows the page — so a white page in dark mode
    // keeps a dark dock, and a dark page in light mode keeps a light one
    // (`76-youtube.png`). A private page is dark whatever the system says.
    val ambient = LocalZenColors.current
    val chromeIsDark = session.isPrivate || ambient.isDark
    // The chrome's own ground.
    val chromeSurface = if (session.isPrivate) BackgroundDark else ambient.background

    // The status bar sits on the page, or on the dimmed backdrop while the
    // page steps back for the address; the navigation bar sits on the chrome.
    // Only while the page is on screen: over the tab overview the deck owns the
    // bars. The page never puts back what it found on a change of its own
    // colour, or it would undo the deck's choice under the overview; it does
    // so only when it leaves.
    val view = LocalView.current
    val systemBars = remember(view) {
        (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
    }
    DisposableEffect(systemBars) {
        val lightStatusBars = systemBars?.isAppearanceLightStatusBars
        val lightNavigationBars = systemBars?.isAppearanceLightNavigationBars
        onDispose {
            if (systemBars != null && lightStatusBars != null && lightNavigationBars != null) {
                if (!pages.isLinkSheet) systemBars.isAppearanceLightStatusBars = lightStatusBars
                systemBars.isAppearanceLightNavigationBars = lightNavigationBars
            }
        }
    }
    // The receded backdrop is always a dark ground.
    val statusOnDark = pageRecedes || splitStatusPageIsDark
    LaunchedEffect(systemBars, pageVisible, statusOnDark, chromeIsDark, drawerOpen, ambient.isDark) {
        if (systemBars == null || !pageVisible) return@LaunchedEffect
        // Over the spaces the bars sit on the app's own ground. Above the link
        // sheet it is the page below it that shows.
        if (!pages.isLinkSheet) {
            systemBars.isAppearanceLightStatusBars = !(if (drawerOpen) ambient.isDark else statusOnDark)
        }
        systemBars.isAppearanceLightNavigationBars = !(if (drawerOpen) ambient.isDark else chromeIsDark)
    }
    // The page stays awake behind the spaces, but the keyboard is not for it.
    LaunchedEffect(drawerOpen) {
        if (!drawerOpen) return@LaunchedEffect
        focusManager.clearFocus()
        hideAddressKeyboard()
    }

    // Asking for a language pack: one clear question before about 30 MB comes
    // down. Nothing of the page leaves the phone. Outside the bar's layout, so
    // tucking the bar away does not take the question with it. Only the page on
    // screen asks: a background page's question would cover another page, and
    // the tab overview covers this one until the reader comes back. The reader
    // covers this page too, and so does a fullscreen video, so the question
    // waits until it closes. A locked private page asks once it is open again.
    if (pageVisible &&
        !drawerOpen &&
        session === pages.active &&
        state.readerArticle == null &&
        !requests.isFullscreen &&
        !locked
    ) {
        (translation as? PageTranslationState.NeedsDownload)?.let { download ->
            // The reader may have marked the site "Never translate" in another
            // page while this automatic question waited: it is withdrawn
            // instead of shown, and confirming it would download nothing.
            LaunchedEffect(translation) { session.translation.revalidateDownloadPrompt() }
            AlertDialog(
                onDismissRequest = { session.translation.cancelDownload() },
                title = { Text(stringResource(R.string.browser_translate_download_title)) },
                text = {
                    val source = translationLanguageName(download.sourceLang)
                    val target = translationLanguageName(download.targetLang)
                    val megabytes = download.bytes?.let { ((it + 500_000) / 1_000_000).coerceAtLeast(1) }
                    Text(
                        if (megabytes == null) {
                            stringResource(R.string.browser_translate_download_text_unsized, source, target)
                        } else {
                            stringResource(R.string.browser_translate_download_text, source, target, megabytes)
                        },
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = { session.translation.confirmDownload() },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.browser_translate_download_confirm))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { session.translation.cancelDownload() },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(R.string.common_cancel))
                    }
                },
            )
        }
    }

    val navigationBarInset = dockNavigationInset()
    val reservedHeight = if (barMinimized) {
        minimizedBarHeight(pillBottomGap())
    } else {
        collapsedBarHeight(singleHidesTopBar) + barBottomGap(navigationBarInset)
    }
    val reservedBottom by animateDpAsState(
        targetValue = if (chromeShown) reservedHeight else 0.dp,
        // When the bar tucks away the page must take the space in one step.
        // Animating it made the web view grow in slices, with a band of empty
        // bar background left over below it the whole time. Into and out of
        // the pill the ground shrinks with the bar, on the bar's own spring,
        // and jumps with it under reduced motion.
        animationSpec = if (chromeShown && !rememberReducedMotion()) {
            MaterialTheme.motionScheme.defaultSpatialSpec()
        } else {
            snap()
        },
        label = "barReserve",
    )

    // The page keeps the height it has with the bar folded, and an open bar
    // lies over its foot (see `PageView.BarRoom`). In minimal mode the folded
    // bar takes nothing. A bar put away in some other way leaves the page the
    // whole screen, which is a new height for it.
    val foldsAway = singleHidesTopBar && !singleIsCompact
    val foldedReserve = if (foldsAway) 0.dp else minimizedBarHeight(pillBottomGap())
    val barFoldTravel = collapsedBarHeight(singleHidesTopBar) + barBottomGap(navigationBarInset) - foldedReserve
    val barOverPage = if (chromeShown || foldsAway) reservedBottom - foldedReserve else 0.dp

    val privateTitle = stringResource(R.string.kept_private_tab)
    val splitDensity = LocalDensity.current
    val splitLayoutDirection = LocalLayoutDirection.current
    val splitTopInsetDp = with(splitDensity) {
        WindowInsets.safeDrawing.getTop(this).toDp().value
    }
    val splitLeftInsetDp = with(splitDensity) {
        WindowInsets.safeDrawing.getLeft(this, splitLayoutDirection).toDp().value
    }
    val splitRightInsetDp = with(splitDensity) {
        WindowInsets.safeDrawing.getRight(this, splitLayoutDirection).toDp().value
    }
    val splitNavigationInsetDp = navigationBarInset.value
    val singleClearanceDp = reservedBottom.value
    // A new page beside this one is in its group, when it is in one.
    fun groupBeside(): String? = pages.active?.id?.let(pages.store::page)?.groupId
    // The same neighbours the deck shows this page between.
    val switchingOrder by pages.store.switchingOrder.collectAsState()
    val sortOrder by pages.store.sortOrder.collectAsState()
    val besideTabs by pages.store.besideTabs.collectAsState()
    val (previousPage, nextPage) = remember(openPages, switchingOrder, besideTabs, sortOrder, splits, session.id) { pages.store.neighbours() }
    // Past the last page there is a new one, as in Safari. Not from a page
    // that is itself still empty.
    val offersNewPage = nextPage == null && effectiveUrl.isNotEmpty()
    // The page and the status bar are one plate here, so it blends from this
    // page's own color into the one the swipe is heading for. No nudge: the
    // background is the app's paper, as in Settings, not a beige version of it.
    val previousPageColor = previousPage?.let { pages.session(it.id) }?.let { peekPageColor(it, defaultSurface) }
    // A split beside this page slides in as a picture of the whole screen.
    val previousIsSplit = previousPage != null && splits.any { it.sideOf(previousPage.id) != null }
    val besideSplit = previousIsSplit || (nextPage != null && splits.any { it.sideOf(nextPage.id) != null })
    val nextPageColor = nextPage?.let { pages.session(it.id) }?.let { peekPageColor(it, defaultSurface) }
        ?: defaultSurface
    // A bar that stands elsewhere on the tab swiped to (above a split's gap,
    // or under one side) leaves with the swipe and comes in at its new place.
    val barSideBySide = LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
    fun raisedBarPlace(pageId: String?) =
        RaisedBarPlace.of(pageId, splits.firstOrNull { pageId != null && it.sideOf(pageId) != null }, barSideBySide)
    val barPlace = raisedBarPlace(session.id)
    val barMovesBack = previousPage != null && raisedBarPlace(previousPage.id) != barPlace
    val barMovesAhead = raisedBarPlace(nextPage?.id) != barPlace
    val barSwipeFade = {
        val span = paneWidth + pageGapPx
        val ahead = if (arrivingId[0] == session.id) arrivingWay.value * span else 0f
        val moved = pageSwipe.value + ahead
        val moves = if (moved < 0) barMovesAhead else barMovesBack
        barArrival.value * if (moves) RaisedBarPlace.fade(moved, span) else 1f
    }
    fun activateSwiped(id: String) {
        val moves = raisedBarPlace(id) != raisedBarPlace(session.id) || pages.store.isSettingUpSplit
        if (moves) barArrival.snap(0f)
        pages.activate(id)
        if (moves) scope.launch { barArrival.animateTo(1f, tween(220)) }
    }
    val livePageColor = {
        val moved = pageSwipe.value
        val span = paneWidth + pageGapPx
        val heading = if (moved < 0) nextPageColor else previousPageColor
        if (moved == 0f || span <= 0f || heading == null) {
            shownBgColor
        } else {
            lerp(shownBgColor, heading, (abs(moved) / span).coerceIn(0f, 1f))
        }
    }

    /**
     * A finger is back on the bar while the page still slides to the tab it
     * was swiped to: that tab is the current one at once, from where it
     * stands. Left to its end, the old slide would switch tabs under the
     * finger, also when it had come back to stay.
     */
    fun takeOverSlide() {
        val (id, way) = slidingTo[0] ?: return
        slidingTo[0] = null
        if (pages.store.page(id) == null) return
        colorJumps = true
        activateSwiped(id)
        pageSwipe.snap(pageSwipe.value - way)
        scope.launch {
            withFrameNanos { }
            withFrameNanos { }
            colorJumps = false
        }
    }

    val swipe = PageSwipe(
        onCancel = {
            pages.finishSwitching()
            barGestureEnded()
            val mine = swipeCount[0]
            scope.launch {
                try {
                    pageSwipe.animateTo(0f, PageSpring)
                } finally {
                    if (mine == swipeCount[0]) pageSwiping = false
                }
            }
        },
        offset = { pageSwipe.value },
        span = { paneWidth + pageGapPx },
        previous = previousPage?.let { peekBar(pages, it, lock, privateTitle) },
        next = nextPage?.let { peekBar(pages, it, lock, privateTitle) } ?: if (offersNewPage) PeekBar(null, "") else null,
        onStart = {
            barGesture = true
            pageSwiping = true
            onSwipeStart()
            arrivedSplitSwipeJob?.cancel()
            arrivedSplitSwipe = null
            swipeCount[0]++
            takeOverSlide()
            pages.beginSwitching()
            pages.prepareNeighbours()
        },
        onPullStart = {
            barGesture = true
            onPullStart(barMinimized)
        },
        onPullChange = onPullChange,
        onPullEnd = { end ->
            onPullEnd(end)
            barGestureEnded()
        },
        onDrag = { amount ->
            val next = pageSwipe.value + amount
            val hasTarget = if (next < 0) nextPage != null || offersNewPage else previousPage != null
            // Page and finger move as one. With nothing that way the page
            // gives a little and comes back.
            pageSwipe.snap(if (hasTarget) next else pageSwipe.value + amount * 0.2f)
        },
        onEnd = { velocity ->
            pages.finishSwitching()
            barGestureEnded()
            val mine = swipeCount[0]
            scope.launch {
                try {
                    val span = paneWidth + pageGapPx
                    var moved = pageSwipe.value
                    val leaving = PageSwipeMotion.leaves(moved, velocity, span)
                    val target = if (moved < 0) nextPage else previousPage
                    val fromPicker = pages.store.isSettingUpSplit
                    if (fromPicker && leaving && target == null && moved < 0 && offersNewPage) {
                        // The page and the picker beside it slide off first, as they are.
                        pageSwipe.animateTo(-span, PageSpring, initialVelocity = velocity)
                        if (mine != swipeCount[0]) return@launch
                        moved = -span
                    }
                    if (leaving && target == null && moved < 0 && offersNewPage) {
                        // Past the last page the new one opens as the finger lets
                        // go, not once the slide is over: its search comes up while
                        // it slides in, the same as the dock's plus.
                        Haptics.perform(context, Haptics.Kind.SELECTION)
                        colorJumps = true
                        // A whole page ahead of the swipe: the old page sees no
                        // change until the new one is composed, and the new one
                        // then sits exactly where the finger left it. The page on
                        // screen may be an earlier arrival: it no longer is one.
                        arrivingId[0] = null
                        arrivingWay.snap(1f)
                        val arriving = pages.open(null, groupId = groupBeside())
                        arrivingId[0] = arriving.id
                        arriving.startSearchHeld()
                        try {
                            while (shownSession.id != arriving.id) withFrameNanos { }
                            // Same spot, now in the arrival's terms.
                            val way = (moved + span) / span
                            pageSwipe.snap(0f)
                            arrivingWay.snap(way)
                            arriving.releaseSearchOnceBuilt()
                            arrivingWay.animateTo(0f, NewPageSlideSpring, initialVelocity = velocity / span)
                        } finally {
                            arriving.holdsSearch = false
                            colorJumps = false
                        }
                    } else if (leaving && target != null) {
                        Haptics.perform(context, Haptics.Kind.SELECTION)
                        val way = if (moved < 0) -span else span
                        slidingTo[0] = target.id to way
                        pageSwipe.animateTo(way, PageSpring, initialVelocity = velocity)
                        // Another swipe took over and switched already.
                        if (mine != swipeCount[0]) return@launch
                        slidingTo[0] = null
                        colorJumps = true
                        // No frame between these: the page is already where it
                        // belongs, and with the swipe still applied both pages
                        // would sit off screen.
                        activateSwiped(target.id)
                        holdSplitSwipe(target.id, fromPicker)
                        pageSwipe.snap(0f)
                        withFrameNanos { }
                        withFrameNanos { }
                        colorJumps = false
                    } else {
                        pageSwipe.animateTo(0f, PageSpring, initialVelocity = velocity)
                    }
                } finally {
                    if (mine == swipeCount[0]) pageSwiping = false
                }
            }
        },
    )

    // The split picker's search field takes the address bar's drags. Its picker
    // stays under the growing page until the finger lets go: it holds the drag.
    val pickerPulls = remember { booleanArrayOf(false) }
    val pickerSwipe = PageSwipe(
        offset = swipe.offset,
        span = swipe.span,
        previous = swipe.previous,
        next = swipe.next,
        onStart = swipe.onStart,
        onDrag = swipe.onDrag,
        onEnd = swipe.onEnd,
        onCancel = swipe.onCancel,
        onPullStart = {
            val closes = splitUi.morphPane != null && splitUi.pickerClosingEpoch == splitUi.morphEpoch
            pickerPulls[0] = !closes
            if (!closes) {
                barGesture = true
                onPullStart(false)
                morphPulledPage(grows = true)
            }
        },
        onPullChange = { if (pickerPulls[0]) onPullChange(it) },
        onPullEnd = { end ->
            if (pickerPulls[0]) {
                pickerPulls[0] = false
                if (onPullEnd(end)) endPulledPicker() else morphPulledPage(grows = false)
                barGestureEnded()
            }
        },
    )

    /**
     * The page slides to the tab beside it, the same as swiping the bar to it.
     * False when a finger took the slide over: it switched tabs already.
     */
    suspend fun slideBeside(id: String, toRight: Boolean): Boolean {
        val fromPicker = pages.store.isSettingUpSplit
        pages.prepareNeighbours()
        Haptics.perform(context, Haptics.Kind.SELECTION)
        pageSwiping = true
        val mine = ++swipeCount[0]
        try {
            val span = paneWidth + pageGapPx
            val way = if (toRight) -span else span
            slidingTo[0] = id to way
            pageSwipe.animateTo(way, PageSpring)
            if (mine != swipeCount[0]) return false
            slidingTo[0] = null
            colorJumps = true
            // No frame between these, as with a swipe to a neighbour: the tab
            // is already composed where it belongs.
            activateSwiped(id)
            holdSplitSwipe(id, fromPicker)
            pageSwipe.snap(0f)
            withFrameNanos { }
            withFrameNanos { }
            colorJumps = false
            return true
        } finally {
            if (mine == swipeCount[0]) {
                pageSwiping = false
                slidingTo[0] = null
            }
        }
    }

    // A link's preview opened in a new tab: the page slides off to the left
    // and the tab comes in from the right, so it is plain that the link is in
    // a tab of its own.
    val slideTarget = pages.slideTarget
    LaunchedEffect(slideTarget) {
        val id = slideTarget ?: return@LaunchedEffect
        if (pages.store.neighbours().second?.id == id && paneWidth > 0) {
            if (!slideBeside(id, toRight = true)) {
                // The order is the swipe's now.
                pages.slideTarget = null
                return@LaunchedEffect
            }
        } else {
            pages.activate(id)
            holdSplitSwipe(id)
        }
        pages.finishSwitching()
        // Cleared last: the effect is keyed on it and would stop mid-slide.
        pages.slideTarget = null
    }

    /** The tab [open] puts on screen is there at once and slides in, while the page before slides off to the left. */
    suspend fun slideIn(open: () -> PageSession?) {
        viewModel.collapseMenu()
        Haptics.perform(context, Haptics.Kind.SELECTION)
        // The page on screen is the one before the new one, also right
        // after a swipe.
        pages.releaseSwitchingOrder()
        if (activeSplit != null) pages.captureActiveTab()
        colorJumps = true
        // One page to the right from its first frame on, which leaves
        // the old page exactly where it is (see the stack's offset).
        // The page on screen may be an earlier arrival: no longer.
        arrivingId[0] = null
        arrivingWay.snap(1f)
        val arriving = open()
        arrivingId[0] = arriving?.id
        try {
            if (arriving == null) return
            arriving.releaseSearchOnceBuilt()
            arrivingWay.animateTo(0f, NewPageSlideSpring)
        } finally {
            arriving?.holdsSearch = false
            colorJumps = false
        }
    }

    suspend fun slideInNewPage(isPrivate: Boolean = false) = slideIn {
        pages.open(null, groupId = groupBeside()).also {
            if (isPrivate) pages.setPrivate(it, true)
            it.startSearchHeld()
        }
    }

    // The dock's plus: the new page is there at once and its search rises. An
    // empty page needs no new one: its search opens instead.
    val openNewPageFromBar: () -> Unit = {
        if (effectiveUrl.isEmpty()) {
            viewModel.beginAddressEdit()
        } else {
            scope.launch { slideInNewPage() }
        }
    }

    fun editAddress() {
        if (barGesture) return
        val activity = context.fragmentActivity()
        if (!locked) {
            viewModel.beginAddressEdit()
        } else if (activity != null) {
            // A split keeps its bar while a half is locked:
            // its address opens only with the page.
            scope.launch {
                if (unlockFront(activity, pages, session)) viewModel.beginAddressEdit()
            }
        }
    }

    fun openFind() {
        viewModel.openFind()
        // A match can be anywhere on the page: a run that
        // is going translates all of it now.
        session.translation.findInPageOpened()
    }

    fun closeFindBar() {
        pageView?.clearMatches()
        viewModel.closeFind()
    }

    // As on iOS: a failed load and the reader have no page to print.
    val canPrint = state.currentUrl.isNotEmpty() && state.pageError == null && state.readerArticle == null
    val stepBack: () -> Unit = { goBackPastError(pageView, state, viewModel) }
    val stepForward: () -> Unit = {
        uncoverPage(pageView, state, viewModel)
        pageView?.goForward()
    }

    // MARK: Shortcuts

    /** Ends the address edit without what its end brings otherwise: the shortcut goes on from here. */
    fun leaveAddressEdit() {
        viewModel.collapseMenu()
        if (session.isBlank(state)) emptyPageLeaves[0] = session.id
        if (!viewModel.state.value.isAddressFocused) return
        hideAddressKeyboard()
        focusManager.clearFocus()
        viewModel.endAddressEdit()
    }

    /** The page left behind goes: a blank one without a trace. */
    fun endLeftPage(leaving: PageSession, wasBlank: Boolean) {
        if (pages.store.page(leaving.id) == null) return
        if (wasBlank) pages.discard(leaving.id) else pages.close(leaving.id)
    }

    suspend fun stepThroughTabs(toRight: Boolean) {
        val blank = session.isBlank(state)
        pages.beginSwitching()
        val target = pages.store.holdStep(toRight)?.let(pages.store::representative)
        if (target != null) {
            leaveAddressEdit()
            val arrived = slideBeside(target.id, toRight)
            // A blank tab is never left behind, here neither.
            if (blank) endLeftPage(session, wasBlank = true)
            if (arrived) pages.store.releaseBeside()
        }
        pages.finishSwitching()
    }

    suspend fun closeShownTab() {
        if (session.isBlank(state)) {
            // Cancelled like its search, whatever that brings back.
            if (state.isAddressFocused) cancelAddressEdit() else closeIfStillEmpty()
            withTimeoutOrNull(1_000) { snapshotFlow { pages.active?.id }.first { it != session.id } }
            return
        }
        leaveAddressEdit()
        if (activeSplit != null) {
            pullSplitPaneShut(session.id, closes = true)
            return
        }
        val next = pages.store.pageAfterClosing(session.id)
        val target = next?.let { pages.store.tabIdFor(it.id) }
        if (next == null || target == null) {
            onLeave()
            return
        }
        pages.store.holdBeside(left = target, right = session.id)
        if (slideBeside(next.id, toRight = false)) {
            pages.close(session.id)
            pages.releaseSwitchingOrder()
        } else {
            // A finger has the pages: this one goes once they rest.
            scope.launch {
                snapshotFlow { pageSwiping }.first { !it }
                endLeftPage(session, wasBlank = false)
            }
        }
    }

    suspend fun reopenTab() {
        if (ClosedPages.entries.value.isEmpty()) return
        val before = session
        val blank = session.isBlank(state)
        val beforeTab = pages.store.tabIdFor(session.id) ?: return
        leaveAddressEdit()
        slideIn {
            onReopenClosed()?.let { page ->
                pages.store.tabIdFor(page.id)?.let { pages.store.holdBeside(left = beforeTab, right = it) }
                pages.session(page.id)
            }
        }
        if (blank) endLeftPage(before, wasBlank = true)
        pages.store.releaseBeside()
    }

    fun openTabSwitcher() {
        if (session.isBlank(state)) {
            // Given up, it goes to the tab switcher instead of the page before.
            session.openedFromTabSwitcher = true
            if (state.isAddressFocused) cancelAddressEdit() else closeIfStillEmpty()
        } else {
            leaveAddressEdit()
            onOpenOverview()
        }
    }

    /** What the bar and the menu do to the page itself, once it is not locked. */
    val runOnPage by rememberUpdatedState<(BrowserCommand) -> Unit> { command ->
        // While the address is edited the bar's own buttons are away too.
        val hasPage = effectiveUrl.isNotEmpty() && !state.isAddressFocused
        if (command != BrowserCommand.FIND) viewModel.collapseMenu()
        when (command) {
            BrowserCommand.EDIT_ADDRESS -> if (!state.isAddressFocused) editAddress()
            BrowserCommand.HISTORY -> if (!state.isAddressFocused) onOpenHistory()
            BrowserCommand.RELOAD -> if (hasPage) reloadPage()
            BrowserCommand.HARD_RELOAD -> if (hasPage) reloadPage(bypassCache = true)
            BrowserCommand.BACK -> if (!state.isAddressFocused) {
                if (state.canStepBack) {
                    stepBack()
                } else if (pages.canReturnToOpener(session.id)) {
                    pages.close(session.id)
                }
            }
            BrowserCommand.FORWARD -> if (hasPage && state.canGoForward) stepForward()
            BrowserCommand.FIND -> if (hasPage) {
                openFind()
                findRequests++
            }
            BrowserCommand.PRINT -> if (hasPage && canPrint) pageView?.page?.printPageContent()
            BrowserCommand.COPY_LINK -> if (hasPage) copyLink(context, effectiveUrl)
            else -> Unit
        }
    }

    val runShortcut by rememberUpdatedState<suspend (BrowserCommand) -> Boolean> { command ->
        when (command) {
            BrowserCommand.NEW_TAB -> if (effectiveUrl.isEmpty()) {
                if (!state.isAddressFocused) viewModel.beginAddressEdit()
            } else {
                leaveAddressEdit()
                slideInNewPage()
            }
            BrowserCommand.NEW_PRIVATE_TAB -> if (effectiveUrl.isEmpty()) {
                pickingImage = false
                if (!session.isPrivate) pages.setPrivate(session, true)
                if (!state.isAddressFocused) viewModel.beginAddressEdit()
            } else {
                leaveAddressEdit()
                slideInNewPage(isPrivate = true)
            }
            BrowserCommand.CLOSE_TAB -> closeShownTab()
            BrowserCommand.REOPEN_TAB -> reopenTab()
            BrowserCommand.NEXT_TAB, BrowserCommand.PREVIOUS_TAB -> stepThroughTabs(stepsRight(command, sortOrder))
            BrowserCommand.TAB_SWITCHER -> openTabSwitcher()
            else -> {
                val activity = context.fragmentActivity()
                if (!locked) {
                    runOnPage(command)
                } else if (activity != null && unlockFront(activity, pages, session)) {
                    // The page without its cover is there a frame later.
                    repeat(2) { withFrameNanos { } }
                    runOnPage(command)
                }
            }
        }
        true
    }

    SideEffect {
        shortcuts.page = page@{ command, press ->
            when {
                command.isCardKey || requests.isFullscreen -> keepsFromPage(command, press)
                command == BrowserCommand.ESCAPE -> {
                    when {
                        state.findVisible -> closeFindBar()
                        state.isAddressFocused -> cancelAddressEdit()
                        state.menuExpanded -> viewModel.collapseMenu()
                        pages.isLinkSheet -> onLeave()
                        else -> return@page false
                    }
                    true
                }
                // The arrow is the text field's. The field has the focus when
                // no view inside the screen does, the page's least of all.
                press.movesCursor && (state.isAddressFocused || (state.findVisible && hostView.isFocused)) -> false
                // The sheet's page is no tab.
                pages.isLinkSheet && command == BrowserCommand.CLOSE_TAB -> {
                    onLeave()
                    true
                }
                pages.isLinkSheet && command !in LinkSheetCommands -> true
                // Beside the split picker the page has no bar of its own, only the swipe.
                startingSplitId != null && command != BrowserCommand.NEXT_TAB && command != BrowserCommand.PREVIOUS_TAB -> true
                else -> {
                    shortcutQueue.add(scope, command, press.repeated) { next ->
                        // The slide before this one, the bar's included, has come to rest.
                        snapshotFlow { !pageSwiping && splitUi.morphPane == null && shownSession.id == pages.active?.id }
                            .first { it }
                        hasShortcuts() && runShortcut(next)
                    }
                    true
                }
            }
        }
    }

    // Behind the page: the tab switcher's fog while a new page is still
    // empty, and while a loaded page steps back for the address. Otherwise it
    // is fully transparent and the page's own plate shows.
    val recededBackdrop = Modifier
        .nebelwaldBackground(alpha = { if (showsEmptyPage) groundAlpha() else 0f })
        // The page before a new one takes the status bar's strip along in its
        // own color. Below the strip the page itself covers this.
        .drawBehind {
            val way = if (arrivingId[0] == session.id) arrivingWay.value else 0f
            if (way > 0f && previousPageColor != null && !previousIsSplit) {
                drawRoundRect(
                    color = previousPageColor,
                    topLeft = Offset((way - 1f) * (paneWidth + pageGapPx) + pageSwipe.value, 0f),
                    size = Size(size.width, size.height / 2f),
                    // Square while it still fills the screen.
                    cornerRadius = CornerRadius(28.dp.toPx() * ((1f - way) * 8f).coerceAtMost(1f)),
                )
            }
        }
        // The page steps back into the dark: one flat ground behind the card,
        // status bar included, so the area above the card, beside it and
        // beside the address panel are all the same colour.
        .drawBehind {
            if (recede > 0f) {
                drawRect(Nebelwald.base(chromeIsDark), alpha = recede)
                drawRect(Color.Black, alpha = recededBackdropScrim(chromeIsDark) * recede)
            }
        }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // A split in flight is transparent around its own card so the
                // deck behind shows through; at rest it lies on black. A new
                // page still fading in has the fog under it anyway.
                if (splitShowing) {
                    if (splitFlightNow == null) drawRect(Color.Black)
                } else if (groundAlpha() >= 1f) {
                    drawRect(livePageColor())
                }
            }
            .then(recededBackdrop),
        color = Color.Transparent,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(if (splitShowing) Modifier else Modifier.statusBarsPadding()),
        ) {
            // A page field keeps the chrome where it is (behind the keys) and
            // gets its own Done control above them, as iOS does.
            val imeVisible = WindowInsets.isImeVisible
            val imeHeight = with(LocalDensity.current) {
                WindowInsets.ime.getBottom(this).toDp()
            }
            // The composer goes back down on the keyboard it came up on.
            val keyboard = WindowInsets.ime
            val density = LocalDensity.current
            var keyboardCarriesBar by remember { mutableStateOf(false) }
            LaunchedEffect(state.isAddressFocused) {
                if (state.isAddressFocused) {
                    keyboardCarriesBar = true
                } else {
                    snapshotFlow { keyboard.getBottom(density) }.first { it == 0 }
                    keyboardCarriesBar = false
                }
            }
            val ridesKeyboard = state.isAddressFocused || keyboardCarriesBar
            val splitScreenDp = Size(maxWidth.value, maxHeight.value)
            val splitUiSideBySide = splitScreenDp.width > splitScreenDp.height
            val splitPageAspect = splitScreenDp.width /
                maxOf(1f, splitScreenDp.height - splitTopInsetDp)
            val splitStageLayout = splitCardLayout ?: SplitCardLayout(
                screen = splitScreenDp,
                top = splitTopInsetDp,
                leading = splitLeftInsetDp,
                trailing = splitRightInsetDp,
            )
            val wantsSplitBar = activeSplit != null && startingSplitId == null &&
                !(splitUi.morphPane != null && splitUi.morphProgress > 0f)
            val splitGeometry = SplitGeometry(
                size = splitScreenDp,
                ratio = splitController.shownRatio,
                sideBySide = splitUiSideBySide,
                gap = SplitStyle.gap * (1f - splitController.closeShut),
                morphPane = splitUi.morphPane,
                morphProgress = splitUi.morphProgress,
                morphTarget = Rect(0f, 0f, splitScreenDp.width, splitScreenDp.height),
            )
            val activeSplitSide = activeSplit?.sideOf(session.id)
            val activeBarFrame = if (wantsSplitBar && activeSplitSide != null) {
                splitChromeFrame(
                    splitGeometry,
                    activeSplitSide,
                    splitUiSideBySide,
                    splitLeftInsetDp,
                    splitRightInsetDp,
                )
            } else {
                null
            }
            val splitBarAtTop = wantsSplitBar && !splitUiSideBySide && activeSplitSide == SplitPane.FIRST
            val splitTouchesBottom = !splitBarAtTop && (activeBarFrame?.let { it.bottom >= splitScreenDp.height - 1f } ?: false)
            val splitBarBottomGap = lerpFloat(
                splitActiveBottomGap(splitTouchesBottom, splitNavigationInsetDp),
                splitPillBottomGap(splitTouchesBottom, splitNavigationInsetDp),
                splitBarMini,
            )
            val imeBottomDp = with(density) { keyboard.getBottom(this).toDp().value }
            val splitPanelBottom = if (activeBarFrame != null) {
                splitScreenDp.height - activeBarFrame.bottom + splitBarBottomGap
            } else {
                0f
            }
            val splitBarBottomInset = if (ridesKeyboard) {
                maxOf(splitPanelBottom, imeBottomDp + 10f)
            } else {
                splitPanelBottom
            }
            val splitBarWidth = if (activeBarFrame != null) {
                minOf(activeBarFrame.width, ZenLayout.MaxContentWidth.value + 32f)
            } else {
                0f
            }
            val splitBarXOffsetDp = if (activeBarFrame != null) {
                (activeBarFrame.left + activeBarFrame.width / 2f) -
                    splitScreenDp.width / 2f
            } else {
                0f
            }
            // A squeezed active pane takes its bar along: the bar sits over
            // the stage, so it shrinks toward the pane's anchor and darkens
            // with it instead of standing full size over the shrunk pane.
            val barSqueezed = wantsSplitBar && activeSplitSide != null &&
                splitController.closingPane == activeSplitSide
            val barArmedAmount by animateFloatAsState(
                targetValue = if (barSqueezed && splitController.armed) 1f else 0f,
                animationSpec = if (reduceMotion) {
                    snap()
                } else {
                    spring(dampingRatio = 0.62f, stiffness = springStiffness(0.28))
                },
                label = "splitBarArmed",
            )
            val barSqueezeScale = if (barSqueezed) {
                val unarmed = 1f - SplitStyle.closeScale * splitController.closeProgress
                unarmed + (SplitStyle.closeArmedScale - unarmed) * barArmedAmount
            } else {
                1f
            }
            val barSqueezeDim = if (!barSqueezed) {
                0f
            } else if (splitController.armed) {
                SplitStyle.closeArmedDim
            } else {
                SplitStyle.closeDim * splitController.closeProgress
            }
            val barSqueezeAnchor = if (barSqueezed && activeSplitSide != null) {
                val paneFrame = splitGeometry.paneFrame(activeSplitSide)
                val ax = if (splitUiSideBySide) {
                    if (activeSplitSide == SplitPane.FIRST) 1f else 0f
                } else {
                    0.5f
                }
                val ay = if (splitUiSideBySide) {
                    0.5f
                } else {
                    if (activeSplitSide == SplitPane.FIRST) 1f else 0f
                }
                Offset(
                    paneFrame.left + paneFrame.width * ax,
                    paneFrame.top + paneFrame.height * ay,
                )
            } else {
                null
            }
            val splitBarPlace = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val activePillDrag: ((SplitPillDrag) -> Unit)? =
                if (wantsSplitBar && activeSplitSide == SplitPane.FIRST && !splitUiSideBySide) {
                    { drag -> splitController.pillDrag = drag }
                } else {
                    null
                }
            val restingSplitPage = activeSplit?.otherId(session.id)?.let { pages.store.page(it) }
            val restingSplitSession = remember(restingSplitPage?.id) {
                restingSplitPage?.let { pages.session(it.id) }
            }
            val restingSplitSide = restingSplitPage?.let { activeSplit?.sideOf(it.id) }
            val restingSplitHidden = state.isAddressFocused || state.menuExpanded ||
                !pageVisible || splitUi.morphPane != null ||
                splitController.closingPane != null || splitController.closing ||
                barGesture || pageSwiping || pages.peek != null
            val activeChromeShown = chromeShown && (startingSplitId == null || state.isAddressFocused)
            val restingPillDrag: ((SplitPillDrag) -> Unit)? =
                if (wantsSplitBar && restingSplitSide == SplitPane.FIRST && !splitUiSideBySide) {
                    { drag -> splitController.pillDrag = drag }
                } else {
                    null
                }
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (colorArrives) Modifier.graphicsLayer { alpha = groundAlpha() } else Modifier),
            ) {
            // Page pane: the page ends where the collapsed bar begins. The open
            // menu draws over the page instead of pushing it up.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (splitShowing) Modifier else Modifier.padding(bottom = reservedBottom))
                    .onSizeChanged { paneWidth = it.width }
                    // The receded card runs on below the pane, and so does a
                    // split beside it, which covers the whole screen.
                    .then(if (recede > 0f || besideSplit) Modifier else Modifier.clipToBounds()),
            ) {
                // While the address is edited the page steps back: a dimmed
                // card with round corners, the app's own background behind it.
                // A new page has nothing to step back and stays put.
                val lockedLabel = stringResource(R.string.kept_private_tab)
                val unlockLabel = stringResource(R.string.private_lock_unlock)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // TalkBack reads nothing of a locked page: only its
                        // name, and the unlock as the action.
                        .then(
                            if (locked && !splitShowing) {
                                Modifier.clearAndSetSemantics {
                                    contentDescription = lockedLabel
                                    onClick(label = unlockLabel) {
                                        unlockPage()
                                        true
                                    }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .graphicsLayer {
                            if (recede > 0f) {
                                // Shrunk until 12dp stays free on each side,
                                // about the top edge, and a touch down.
                                transformOrigin = TransformOrigin(0.5f, 0f)
                                val margin = 12.dp.toPx()
                                if (size.width > 0f) {
                                    scaleX = 1f - margin * 2f / size.width * recede
                                    scaleY = scaleX
                                }
                                translationY = 6.dp.toPx() * recede
                            }
                        }
                        // The page ends where the bar begins; while it stands
                        // back its plate runs on below it, behind the address
                        // panel and off the screen, so the card never shows a
                        // bottom edge.
                        .drawBehind {
                            if (recede > 0f) {
                                val plate = Rect(0f, size.height - 1f, size.width, size.height * 2f)
                                drawRect(livePageColor(), plate.topLeft, plate.size)
                                drawRect(Color.Black.copy(alpha = RecededCardDim * recede), plate.topLeft, plate.size)
                            }
                        }
                        // Round corners at the top only.
                        .then(
                            if (recede > 0f || !besideSplit) {
                                Modifier.clip(RoundedCornerShape(topStart = 40.dp * recede, topEnd = 40.dp * recede))
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    // Where the bar just was, the web view draws a frame late.
                    // Until then that strip has the page's own colour, not the
                    // site's theme colour, which would flash there.
                    if (linkPeekShowing && !splitShowing) {
                        pages.peekLift?.let { lift ->
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(collapsedBarHeight(hidesTopBar) + barBottomGap(navigationBarInset))
                                    .background(Color(lift.fill)),
                            )
                        }
                    }
                    PageStack(
                        pages = pages,
                        active = session,
                        requests = requests,
                        pageVisible = pageVisible,
                        offset = {
                            val ahead = if (arrivingId[0] == session.id) arrivingWay.value else 0f
                            pageSwipe.value + ahead * (paneWidth + pageGapPx)
                        },
                        gap = pageGapPx,
                        offersNewPage = offersNewPage,
                        blockingSettings = blockingSettings,
                        consentBundle = consentBundle,
                        forceDark = forceDark,
                        forceDarkSchedule = forceDarkSchedule,
                        onActiveScroll = onPageScroll,
                        onActivePageStarted = {
                            barHiddenOn = null
                            scroll.downRun = 0
                            scroll.lastY = 0
                        },
                        liftsLinks = linkPreviews && !rememberReducedMotion(),
                        onHitLongPress = { menu, at, lift ->
                            val link = menu.link
                            // With previews off the press is the plain link
                            // menu, not the peek card.
                            // One buzz for the press: the page's own is off.
                            Haptics.perform(context, Haptics.Kind.LONG_PRESS)
                            if (link != null && linkPreviews) {
                                pages.peekLink(link, session, at, lift)
                            } else {
                                lift?.release()
                                hitMenu = menu
                            }
                        },
                        onPullRefresh = { target -> reloadPage(target = target) },
                        splitUi = splitUi,
                        activeSplit = activeSplit,
                        startingSplitId = startingSplitId,
                        splitInsets = SplitLayoutInsets(
                            top = splitTopInsetDp,
                            left = splitLeftInsetDp,
                            right = splitRightInsetDp,
                            navigation = splitNavigationInsetDp,
                            singleClearance = singleClearanceDp,
                            barHidden = barOverPage.value,
                            barTravel = barFoldTravel.value,
                        ),
                        splitLayout = splitStageLayout,
                        splitFlight = splitFlightNow,
                        splitGlowReads = pageVisible && !state.menuExpanded && !state.isAddressFocused &&
                            !pageSwiping,
                        activeBarMini = splitBarMini,
                        reduceMotion = reduceMotion,
                        onSplitPaneTouched = { pageId -> activateSplitHalf(pageId) },
                        onUnlockPage = unlockPageFor,
                        picker = {
                            startingSplitId?.let { firstId ->
                                SplitPagePicker(
                                    pages = pages,
                                    excluding = firstId,
                                    pageAspect = splitPageAspect,
                                    safeTop = if (splitUiSideBySide) splitTopInsetDp else 0f,
                                    safeBottom = splitNavigationInsetDp,
                                    safeLeading = 0f,
                                    safeTrailing = splitRightInsetDp,
                                    onPickPage = { pageId -> completeSplit(pageId) },
                                    onSearch = {
                                        if (!splitUi.searchingForSplit && !barGesture) {
                                            splitUi.searchingForSplit = true
                                            viewModel.onAddressTextChange(TextFieldValue(""))
                                            viewModel.beginAddressEdit()
                                            viewModel.onAddressTextChange(TextFieldValue(""))
                                        }
                                    },
                                    splitLayout = splitStageLayout,
                                    handlesBack = !drawerOpen && !splitUi.searchingForSplit,
                                    searchSwipe = pickerSwipe,
                                    onCancel = ::closeSplitPicker,
                                )
                            }
                        },
                        onSwap = ::swapSplit,
                        onEqualSize = ::equalizeSplit,
                        onSeparate = ::separateSplit,
                        onPullShut = { side ->
                            if (startingSplitId != null) {
                                closeSplitPicker()
                            } else {
                                activeSplit?.pageId(side)?.let(::pullSplitPaneShut)
                            }
                        },
                        onRatioCommit = { ratio ->
                            activeSplit?.id?.let { splitId -> pages.setSplitRatio(ratio, splitId) }
                        },
                        onSwapSnapshotAppear = { },
                    )

                    arrivedSplitSwipe?.let { tab ->
                        SplitSwipePreview(
                            tab = tab,
                            pages = pages,
                            layout = splitStageLayout,
                            corner = splitCornerDp,
                            offsetX = { 0f },
                            underStatusBar = !splitShowing,
                            modifier = Modifier.zIndex(1f),
                            alpha = arrivedSplitSwipeAlpha.value,
                        )
                    }

                    if (state.readerArticle != null && !splitShowing) {
                        MiniBrowserReader(
                            article = state.readerArticle!!,
                            onClose = viewModel::closeReader,
                        )
                    }

                    if (session.isPrivate && session.isBlank(state) && !splitShowing) {
                        PrivatePageNote()
                    }

                    if (!splitShowing) state.pageError?.let { error ->
                        BrowserErrorPanel(
                            error = error,
                            host = pageHost(state.failedUrl) ?: addressDisplay(state.failedUrl),
                            isLoading = state.isLoading,
                            onRetry = {
                                val target = state.failedUrl
                                if (error == BrowserPageError.CRASHED) viewModel.clearPageError()
                                openAddressTarget(target)
                            },
                            // The reader accepted the site's certificate: this
                            // host is remembered, so the load below and every
                            // later one go through without asking again.
                            onVisitAnyway = onVisitAnyway@{
                                val target = state.failedUrl
                                if (error == BrowserPageError.HTTPS_UNAVAILABLE) {
                                    // The reader chose the plain connection: this
                                    // host loads over HTTP until the app closes.
                                    pageHost(target)?.let(HttpsOnly::allow)
                                    HttpsOnly.downgrade(target)?.let(::openAddressTarget)
                                    return@onVisitAnyway
                                }
                                pageHost(target)?.let { session.permissions.trustCertificate(it) }
                                // The store is the only decision point, but the
                                // engine keeps the certificates it was told to
                                // accept: an earlier one, the certificate just
                                // replaced among them, would load without asking
                                // again. Every host comes back to the store now.
                                Engine.forgetCertificates()
                                openAddressTarget(target)
                            },
                        )
                    }

                    // The card itself dims as it steps back; the backdrop
                    // around it has its own, deeper shade.
                    if (recede > 0f) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .drawBehind {
                                    drawRect(Color.Black, alpha = RecededCardDim * recede)
                                },
                        )
                    }

                    if (locked && showsLockCover && !splitShowing) {
                        val cardBandMinimal = (minimalChrome || compactChrome) &&
                            LocalSpacesDrawer.current != null &&
                            effectiveUrl.isNotEmpty()
                        val coverPadding = with(LocalDensity.current) {
                            PaddingValues(
                                top = WindowInsets.statusBars.getTop(this).toDp(),
                                // The same band the card is cut by, so the eyes
                                // stand where they stood on the card.
                                bottom = pageBottomBand(dockNavigationInset(), cardBandMinimal),
                            )
                        }
                        // Nothing reaches the page under the cover: no scroll,
                        // no tap, no long press on a link. A layer of its own
                        // below the cover, so the Unlock button's taps, drawn
                        // above it, are never cut short.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent().changes.forEach { it.consume() }
                                        }
                                    }
                                },
                        )
                        PrivatePageCover(
                            contentPadding = coverPadding,
                            onUnlock = unlockPage,
                        )
                    }
                }

                // The receded card takes no touches: a tap ends the edit, as
                // the composer's Cancel does.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (pageRecedes) {
                                Modifier.pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false).consume()
                                        finishAddressEdit()
                                        do {
                                            val event = awaitPointerEvent()
                                            event.changes.forEach { it.consume() }
                                        } while (event.changes.any { it.pressed })
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
                )


                if (state.findVisible) {
                    ZenTheme(darkTheme = chromeIsDark, jumps = colorJumps, systemInk = session.isPrivate) {
                    MiniBrowserFindBar(
                        query = state.findQuery,
                        progress = state.findProgress,
                        barColor = barColor,
                        onQueryChange = viewModel::setFindQuery,
                        onNext = { pageView?.findNext(true) },
                        onPrevious = { pageView?.findNext(false) },
                        onClose = ::closeFindBar,
                        focusRequests = findRequests,
                    )
                    }
                }

                // Deferred Space Pinning Banner (floats above the bar). Fully
                // qualified: the ColumnScope overload would shadow this one.
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.showPinBanner,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp, start = 20.dp, end = 20.dp)
                        .widthIn(max = ZenLayout.MaxContentWidth),
                ) {
                    PinBanner(
                        state = state,
                        allSpaces = allSpaces,
                        context = context,
                        viewModel = viewModel,
                    )
                }

                // Normal-save fallback notice (same banner styling, anchored
                // to the top so it never collides with the destination banner).
                // Keep the last notice while it animates out.
                var shownNotice by remember { mutableStateOf<MiniBrowserViewModel.Notice?>(null) }
                LaunchedEffect(state.notice) {
                    state.notice?.let { shownNotice = it }
                }
                androidx.compose.animation.AnimatedVisibility(
                    // A locked page shows nothing of itself, notices included.
                    visible = state.notice != null && !locked,
                    enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp, start = 20.dp, end = 20.dp)
                        .widthIn(max = ZenLayout.MaxContentWidth),
                ) {
                    NoticeBanner(notice = shownNotice)
                }

                // A blocked popup or redirect: a small pill with its action and
                // a close, above the bar. Keep the last one while it animates out.
                var shownActionNotice by remember { mutableStateOf<BrowserActionNotice?>(null) }
                LaunchedEffect(state.actionNotice) {
                    state.actionNotice?.let { shownActionNotice = it }
                }
                val actionNoticeLift = when {
                    state.showPinBanner && downloadTasks.isNotEmpty() -> 128.dp
                    state.showPinBanner || downloadTasks.isNotEmpty() -> 64.dp
                    else -> 0.dp
                }
                // With the bar tucked away the page runs to the screen's edge,
                // so nothing else keeps the pill off the gesture bar: it takes
                // the navigation inset itself. With the bar shown, the bar's own
                // height already covers it.
                val actionNoticeInset = if (barVisible) 0.dp else navigationBarInset
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.actionNotice != null && !locked,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom = 16.dp + actionNoticeLift + actionNoticeInset,
                            start = 20.dp,
                            end = 20.dp,
                        )
                        .widthIn(max = ZenLayout.MaxContentWidth),
                ) {
                    BrowserActionNoticeBanner(
                        notice = shownActionNotice,
                        onAction = { viewModel.runActionNotice(shownActionNotice) },
                        onDismiss = viewModel::dismissActionNotice,
                    )
                }

                // The browser's downloads, above the bar. The capsule rides
                // over the pin banner so the two never cover each other.
                val capsuleLift by animateDpAsState(
                    targetValue = if (state.showPinBanner) 64.dp else 0.dp,
                    label = "downloadCapsuleLift",
                )
                androidx.compose.animation.AnimatedVisibility(
                    visible = downloadTasks.isNotEmpty(),
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp + capsuleLift, start = 20.dp, end = 20.dp)
                        .widthIn(max = ZenLayout.MaxContentWidth),
                ) {
                    DownloadCapsule(tasks = downloadTasks)
                }
            }

                // The bar's ground: solid, so the page ends above it, with a
                // breath of the page's colours. Its top edge is where the
                // sampler reads the page.
                if (!splitShowing) {
                    val glowRowsPx = with(LocalDensity.current) { 3.dp.roundToPx() }
                    val linkSheet = LocalLinkSheet.current
                    Spacer(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(reservedBottom)
                            .onGloballyPositioned {
                                val b = it.boundsInWindow()
                                glowSampler.setGround(b.left, b.top, b.right, glowRowsPx)
                                linkSheet?.onBarTop?.invoke(b.top)
                            }
                            .barGround(barGlow, chromeIsDark),
                    )
                }
            }

            // The open menu owns the screen, the page behind it takes
            // no touches, and a touch anywhere outside the bar closes the menu.
            // The sheet's scrim dims the page only: the bars sit above it,
            // untouched, as when the menu is closed.
            val menuScrim by animateFloatAsState(
                targetValue = if (state.menuExpanded) 1f else 0f,
                animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                label = "menuScrim",
            )
            if (menuScrim > 0f) {
                // Over the page only: the bar's ground below stays as bright
                // as its buttons, so the bars read untouched. In a split the
                // bars float in their panes, so the dim covers the whole
                // screen, the strip behind the resting pill and the system
                // navigation bar included.
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(if (splitShowing) Modifier else Modifier.padding(bottom = reservedBottom))
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f * menuScrim)),
                )
                // The strip under a split's bar takes on the sheet standing on
                // it, like the ordinary bar's ground does, inside the pane's
                // own corners.
                if (!splitBarAtTop && activeBarFrame != null && activeSplitSide != null) {
                    val paneFrame = splitGeometry.paneFrame(activeSplitSide)
                    val stripShape = SplitPaneShape(
                        SplitStyle.paneRadii(
                            activeSplitSide,
                            splitUiSideBySide,
                            rememberDisplayCornerPx() / density.density,
                        ),
                    )
                    ZenTheme(darkTheme = chromeIsDark, jumps = colorJumps, systemInk = session.isPrivate) {
                        Box(
                            Modifier
                                .offset(paneFrame.left.dp, paneFrame.top.dp)
                                .size(paneFrame.width.dp, paneFrame.height.dp)
                                .graphicsLayer { alpha = menuScrim }
                                .clip(stripShape),
                        ) {
                            Spacer(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    // A hair up under the sheet: no gap from rounding.
                                    .height((splitBarBottomGap + SplitActiveBarHeightDp + 1f).dp)
                                    .background(LocalZenColors.current.grouped),
                            )
                        }
                    }
                }
            }
            if (state.menuExpanded) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false).consume()
                                viewModel.collapseMenu()
                                // The rest of this touch goes nowhere either.
                                do {
                                    val event = awaitPointerEvent()
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                )
            }

            AnimatedVisibility(
                visible = activeChromeShown,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it }),
                modifier = if (wantsSplitBar && activeBarFrame != null) {
                    Modifier
                        .align(if (splitBarAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                        .padding(
                            top = if (splitBarAtTop) (splitTopInsetDp + splitBarBottomGap).dp else 0.dp,
                            bottom = when {
                                !splitBarAtTop -> splitBarBottomInset.dp
                                ridesKeyboard -> imeBottomDp.dp
                                else -> 0.dp
                            },
                        )
                        .offset {
                            val span = (paneWidth + pageGapPx).coerceAtLeast(1f)
                            // The pill stays put, as below a single page.
                            val barTravel = if (barMinimized) 0f else splitBarWidth * density.density * 0.62f
                            IntOffset(
                                (splitBarXOffsetDp * density.density).roundToInt() +
                                    (pageSwipe.value * barTravel / span).roundToInt(),
                                0,
                            )
                        }
                        .width(splitBarWidth.coerceAtLeast(1f).dp)
                        .onPlaced { splitBarPlace[0] = it }
                        .graphicsLayer {
                            alpha = chromeAlpha() * (1f - barSqueezeDim) * barSwipeFade()
                            val anchorDp = barSqueezeAnchor
                            val place = splitBarPlace[0]?.takeIf { it.isAttached }
                            if (anchorDp != null && place != null && size.width > 0f && size.height > 0f) {
                                val topLeft = place.positionInRoot()
                                transformOrigin = TransformOrigin(
                                    (anchorDp.x * density.density - topLeft.x) / size.width,
                                    (anchorDp.y * density.density - topLeft.y) / size.height,
                                )
                                scaleX = barSqueezeScale
                                scaleY = barSqueezeScale
                            }
                        }
                } else {
                    Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            alpha = chromeAlpha() * barSwipeFade()
                            translationY = chromeDrop() * (size.height + 48.dp.toPx())
                        }
                        // Only the address composer rides the keyboard. A page
                        // field must not push the whole bar up into the page.
                        .then(if (ridesKeyboard) Modifier.imePadding() else Modifier)
                },
            ) {
                ZenTheme(darkTheme = chromeIsDark, jumps = colorJumps, systemInk = session.isPrivate) {
                    CompositionLocalProvider(LocalBarGlow provides if (splitShowing) null else barGlow) {
                    MiniBrowserBar(
                        searchHeld = session.holdsSearch,
                        minimized = barMinimized,
                        onExpand = {
                            barHiddenOn = null
                            scroll.downRun = 0
                        },
                        splitBar = wantsSplitBar,
                        splitBarAtTop = splitBarAtTop,
                        onPillDrag = activePillDrag,
                        splitActive = activeSplit != null,
                        keepOpen = activeTab?.let { tab -> tab.staysOpen.takeIf { pages.offersKeepOpen(tab) } },
                        onToggleKeepOpen = {
                            activeTab?.let { tab ->
                                Haptics.perform(context, Haptics.Kind.SELECTION)
                                pages.store.setStaysOpen(tab, !tab.staysOpen)
                            }
                        },
                        onSplitView = ::beginSplitSetup,
                        onSwapSplit = ::swapSplit,
                        onSeparateSplit = ::separateSplit,
                        state = state,
                        viewModel = viewModel,
                        signedIn = signedIn,
                        onClose = onLeave,
                        leavesToSpaces = LocalSpacesDrawer.current != null,
                        hidesTopBar = hidesTopBar,
                        compactBar = compactBar,
                        locked = locked,
                        beforeMenu = { open ->
                            val activity = context.fragmentActivity()
                            if (!locked) {
                                open()
                            } else if (activity != null) {
                                scope.launch {
                                    if (unlockFront(activity, pages, session)) open()
                                }
                            }
                        },
                        onNewPage = openNewPageFromBar,
                        pageCount = tabCount,
                        onOpenPages = onOpenOverview,
                        canReturnToOpener = pages.canReturnToOpener(session.id),
                        onReturnToOpener = { pages.close(session.id) },
                        backHistory = if (locked) null else navHistory(pages, session, state) {
                            entriesBehind(
                                pageView?.places(),
                                reveals = revealsPage(pageView, state),
                                opener = openerEntry(pages, session.id, lock, privateTitle),
                            )
                        },
                        forwardHistory = if (locked) null else navHistory(pages, session, state) {
                            entriesAhead(pageView?.places())
                        },
                        swipe = swipe,
                        effectiveUrl = effectiveUrl,
                        addressText = state.addressText,
                        onAddressTextChange = viewModel::onAddressTextChange,
                        focusRequester = focusRequester,
                        ridesKeyboard = ridesKeyboard,
                        onAddressFocusedChange = { focused ->
                            if (focused || (!pickingImage && !pages.isCovered)) viewModel.onAddressFocusChange(focused)
                        },
                        onBeginAddressEdit = ::editAddress,
                        onCancelAddressEdit = ::cancelAddressEdit,
                        onSubmitAddress = { input ->
                            if (splitUi.searchingForSplit) {
                                finishSplitSearch(formatBrowserInput(input))
                            } else {
                                val target = viewModel.submitAddress(input)
                                addressSubmitted = target.isNotEmpty()
                                openAddressTarget(target)
                                finishAddressEdit()
                            }
                        },
                        isPrivate = session.isPrivate.takeIf {
                            session.isBlank(state)
                        },
                        onTogglePrivate = {
                            // A picture picked for a private page is never sent
                            // from a normal one, nor the other way round.
                            pickingImage = false
                            pages.setPrivate(session, !session.isPrivate)
                        },
                        onImageSearch = if (offersImageSearch && !splitUi.searchingForSplit) {
                            { source ->
                                pickingImage = true
                                // Left up, Android would raise it again over
                                // the results once the picker is gone.
                                if (source != ImageSearchSource.CLIPBOARD) keyboardController?.hide()
                                pickImage(source)
                            }
                        } else {
                            null
                        },
                        permissions = session.permissions,
                        translationRules = session.translationRules,
                        onPickSuggestion = { suggestion ->
                            if (splitUi.searchingForSplit) {
                                finishSplitSearch(SearchSuggestions.target(suggestion, SearchEngines.current))
                            } else {
                                val target = viewModel.selectSuggestion(suggestion)
                                addressSubmitted = target.isNotEmpty()
                                openAddressTarget(target)
                                finishAddressEdit()
                            }
                        },
                        onPickVisit = { visit ->
                            if (splitUi.searchingForSplit) {
                                finishSplitSearch(visit.url)
                            } else {
                                val target = viewModel.selectVisit(visit)
                                addressSubmitted = target.isNotEmpty()
                                openAddressTarget(target)
                                finishAddressEdit()
                            }
                        },
                        // A private page shows none: they belong to the normal profile.
                        essentials = if (session.isPrivate) emptyList() else essentials,
                        onOpenEssential = { url ->
                            if (splitUi.searchingForSplit) {
                                finishSplitSearch(url)
                            } else {
                                val target = viewModel.submitAddress(url)
                                addressSubmitted = target.isNotEmpty()
                                openAddressTarget(target)
                                finishAddressEdit()
                            }
                        },
                        onRemoveEssential = { essential ->
                            essential.customId?.let { SearchEssentialsStore.removeCustom(context, it) }
                        },
                        canAddEssential = essentialsState.acceptsAdditions(signedIn) &&
                            !session.isPrivate &&
                            state.pageError == null &&
                            (effectiveUrl.startsWith("https://") || effectiveUrl.startsWith("http://")),
                        isEssential = essentialsState.containsCustom(effectiveUrl),
                        essentialsFull = essentialsState.isFull,
                        onToggleEssential = {
                            Haptics.perform(context, Haptics.Kind.SELECTION)
                            if (essentialsState.containsCustom(effectiveUrl)) {
                                SearchEssentialsStore.removeCustomUrl(context, effectiveUrl)
                            } else {
                                SearchEssentialsStore.addCustom(context, effectiveUrl, state.currentTitle)
                            }
                        },
                        // A page that failed to load has nothing worth pinning.
                        canPin = signedIn && allSpaces.isNotEmpty() && state.pageError == null,
                        pinAvailable = signedIn && allSpaces.isNotEmpty(),
                        onBack = stepBack,
                        onForward = stepForward,
                        onReload = { reloadPage() },
                        onStop = { pageView?.stopLoading() },
                        onHardReload = { reloadPage(bypassCache = true) },
                        onReloadWithoutBlocking = {
                            // A failed load has no page to show unblocked, and
                            // an empty page has nothing loaded yet.
                            if (state.pageError == null && state.currentUrl.isNotEmpty() && effectiveUrl.isNotEmpty()) {
                                // The page is loaded once as the site made it.
                                // Blocking comes back on by itself when the
                                // page is left: the blocker forgets the
                                // original page at the next site's start.
                                blocker.restoreOriginal(effectiveUrl)
                                viewModel.onShowingOriginalChange(true)
                                session.blockingReload++
                            }
                        },
                        onCopyLink = CopyLinkAction(
                            menuOpen = state.menuExpanded,
                            // The button taps itself, once its check stands.
                            copy = { copyLink(context, effectiveUrl, haptic = false) },
                            done = viewModel::collapseMenu,
                        ),
                        onFind = ::openFind,
                        onSendToDevice = { onSendToDevice(effectiveUrl, state.currentTitle) }.takeIf { canSendToDevice },
                        onShare = {
                            // A shortcut would outlive the private page, and a
                            // failed load has no page to add.
                            val addable = pageView.takeUnless { session.isPrivate || state.pageError != null }
                            sharePage(
                                context,
                                addable,
                                effectiveUrl,
                                state.currentTitle,
                                offersSendToDevice = canSendToDevice,
                            )
                        },
                        onOpenDownloads = onOpenDownloads,
                        menuExtras = PageMenuExtras(
                            tabGroup = activeTab?.let { tab -> menuTabGroup(tab, pages, viewModel, context) },
                            forceDark = forceDark,
                            onForceDarkChange = onSetForceDark,
                            onOpenHistory = onOpenHistory,
                            canPrint = canPrint,
                            onPrint = { pageView?.page?.printPageContent() },
                        ),
                        onManageExtensions = onManageExtensions.takeIf { runsExtensions && !pages.frontTabIsPrivate() },
                        onPin = { kind ->
                            Haptics.perform(context, Haptics.Kind.CONFIRM)
                            viewModel.triggerPinBanner(kind)
                        },
                        blockingSettings = blockingSettings,
                        blockingHost = pageHost(effectiveUrl),
                        onSiteBlockingChange = { category, on ->
                            pageHost(effectiveUrl)?.let { host ->
                                ContentBlocking.update(blockingSettings.withSite(category, host, on))
                                // As below: a switch ends "Reload without blocking".
                                blocker.blockAgain()
                                viewModel.onShowingOriginalChange(false)
                                // The page reloads so the new switches apply.
                                session.blockingReload++
                            }
                        },
                        onAdsTrackersChange = { on ->
                            pageHost(effectiveUrl)?.let { host ->
                                // Only the categories Settings has on are the
                                // site's to turn off; a category off in
                                // Settings is never turned on from here.
                                var updated = blockingSettings
                                if (blockingSettings.isOn(BlockCategory.ADS)) {
                                    updated = updated.withSite(BlockCategory.ADS, host, on)
                                }
                                if (blockingSettings.isOn(BlockCategory.TRACKERS)) {
                                    updated = updated.withSite(BlockCategory.TRACKERS, host, on)
                                }
                                ContentBlocking.update(updated)
                                // Blocking is back on for this page before it
                                // reloads: the switch must never read On while
                                // the page is still the unblocked copy.
                                blocker.blockAgain()
                                viewModel.onShowingOriginalChange(false)
                                // The page reloads so the new switches apply.
                                session.blockingReload++
                            }
                        },
                        translation = translation,
                        canTranslatePage = canTranslatePage,
                        onTranslateRow = {
                            // The menu closes like the reader row's does.
                            viewModel.collapseMenu()
                            if (translation.isBusy || translation is PageTranslationState.Translated) {
                                session.translation.showOriginal()
                            } else {
                                session.translation.translate()
                            }
                        },
                        onTranslationRuleChange = { rule ->
                            // Site settings can name the address of a load that
                            // failed while the page still shows the document
                            // before it. Only a rule for the site the page
                            // really shows may act on the page, and end its
                            // memory; the failed site's rule is just saved.
                            // The settings and the document are compared under
                            // the rule's own key, the way rules are stored:
                            // `www.` and case never split one site in two.
                            val shownKey = pageHost(effectiveUrl)?.let(::siteTranslationKey)
                            val documentKey = session.translation.documentSite?.let(::siteTranslationKey)
                            if (shownKey != null && shownKey == documentKey) {
                                // A site the reader said "Never" to is not this
                                // tab's to translate by itself any more.
                                session.translation.siteRuleChanged(rule)
                                // A rule the reader picked acts on the open page
                                // at once, the same calls the translate row makes.
                                when (siteRuleAction(rule, translation)) {
                                    SiteRuleAction.TRANSLATE -> session.translation.translateFromRule()
                                    SiteRuleAction.SHOW_ORIGINAL -> session.translation.showOriginal()
                                    SiteRuleAction.NONE -> Unit
                                }
                            }
                        },
                        barColor = barColor,
                        onControlsTop = glowSampler::setControlsTop,
                    )
                    }
                }
            }

            if (
                wantsSplitBar &&
                restingSplitPage != null &&
                restingSplitSession != null &&
                restingSplitSide != null
            ) {
                ZenTheme(darkTheme = restingSplitSession.isPrivate || ambient.isDark) {
                    SplitRestingPillOverlay(
                        controller = splitController,
                        side = restingSplitSide,
                        restingSession = restingSplitSession,
                        splitInsets = SplitLayoutInsets(
                            top = splitTopInsetDp,
                            left = splitLeftInsetDp,
                            right = splitRightInsetDp,
                            navigation = splitNavigationInsetDp,
                            singleClearance = singleClearanceDp,
                        ),
                        visible = !restingSplitHidden,
                        locked = lock.isLocked(restingSplitSession.privateLockId),
                        reduceMotion = reduceMotion,
                        onActivate = { activateSplitHalf(restingSplitPage.id) },
                        onPillDrag = restingPillDrag,
                    )
                }
            }

            if (imeVisible && !ridesKeyboard) {
                PageKeyboardDone(
                    bottomInset = imeHeight + 12.dp,
                    onClick = {
                        pageView?.evaluateJavascript(
                            "document.activeElement && document.activeElement.blur()",
                        )
                        val keyboard = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        keyboard?.hideSoftInputFromWindow(pageView?.windowToken, 0)
                    },
                )
            }
        }
    }

    hitMenu?.let { menu ->
        // The image actions, shared by both menus: a link that wraps an image
        // offers them below the link's own group.
        val saveImage: () -> Unit = {
            hitMenu = null
            val image = menu.image
            val view = pageView
            if (image != null && view != null) {
                // Chosen by the reader, so it goes straight to Downloads with
                // the same notices a page's own download gets.
                requests.forSession(session).download(
                    view,
                    BrowserDownload(
                        url = image,
                        userAgent = view.userAgent,
                        contentDisposition = null,
                        mimeType = null,
                        referer = downloadReferrer(effectiveUrl, image),
                        dataContext = view.dataContext,
                        pageUrl = effectiveUrl,
                        isPrivate = session.isPrivate,
                    ),
                )
            }
        }
        val openImageInNewPage: (() -> Unit)? = if (pages.isLinkSheet) null else {
            {
                hitMenu = null
                menu.image?.let { image ->
                    pages.capture(session)
                    pages.open(image, openerId = session.id)
                }
            }
        }
        val copyImage: () -> Unit = {
            hitMenu = null
            menu.image?.let { copyLink(context, it) }
        }

        if (menu.link != null) {
            // Link previews are off: the plain link menu stands in for the
            // peek card, with the link's own actions.
            val link = menu.link
            // A web link another app claims (an app link) offers that app, but
            // only when the reader asks for it from this menu. From Android 11
            // on the system finds the app when asked to open it, so every web
            // link offers it; a link no app takes says so then.
            val canOpenInApp = remember(link) {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ||
                    nonBrowserApp(context, Uri.parse(link)) != null
            }
            LinkMenu(
                menu = menu,
                canOpenInApp = canOpenInApp,
                onOpenInApp = {
                    hitMenu = null
                    if (!openURLInApp(context, Uri.parse(link))) viewModel.onLinkUnavailable()
                },
                onOpenInNewPage = if (pages.isLinkSheet) null else {
                    {
                        hitMenu = null
                        pages.capture(session)
                        pages.open(link, openerId = session.id)
                    }
                },
                onShare = {
                    hitMenu = null
                    shareUrl(context, link, "")
                },
                // A link that wraps an image offers the image's actions below
                // its own, as the same press does with previews on.
                onSaveImage = saveImage,
                onOpenImageInNewPage = openImageInNewPage,
                onCopyImage = copyImage,
                onDismiss = { hitMenu = null },
            )
        } else {
            // An image without a link: only its own actions.
            ImageMenu(
                menu = menu,
                onSaveImage = saveImage,
                onOpenImageInNewPage = openImageInNewPage,
                onCopyImage = copyImage,
                onDismiss = { hitMenu = null },
            )
        }
    }

    // The page's title, where it goes, and one check to save or move it.
    BrowserBookmarkSheetHost(viewModel, locked)

    // Keep the find bar's matches in sync with the query.
    LaunchedEffect(state.findVisible, state.findQuery) {
        if (!state.findVisible) {
            pageView?.clearMatches()
            return@LaunchedEffect
        }
        if (state.findQuery.isEmpty()) {
            pageView?.clearMatches()
            viewModel.setFindProgress(null)
        } else {
            pageView?.findAll(state.findQuery)
        }
    }
}

// MARK: - Pages

/**
 * Pages settle on this. It ends once they stop visibly moving: the spring's
 * own threshold keeps it going for half a second after that, with the bar
 * waiting on it.
 */
private val PageSpring = spring<Float>(stiffness = 500f, visibilityThreshold = 3f)

/** The page before sliding off a new one, as a share of the way. */
private val NewPageSlideSpring = spring<Float>(stiffness = 440f, visibilityThreshold = 0.002f)

/** How long the overview's content takes to fade for a new page. */
private const val NewPageFadeMs = 250

/** In its search from the first frame, with the sheet and the keyboard still waiting. */
private fun PageSession.startSearchHeld() {
    opensWithSearch = false
    holdsSearch = true
    viewModel.beginAddressEdit()
}

/** Building the page's view holds the main thread; the search and every move start after it. */
private suspend fun PageSession.releaseSearchOnceBuilt() {
    var waited = 0
    while (pageView == null && waited++ < 40) withFrameNanos { }
    withFrameNanos { }
    holdsSearch = false
}

/** The plate color a page brings with it. */
private fun peekColor(session: PageSession, surface: Color): Color {
    val state = session.viewModel.state.value
    return (state.siteThemeColor.takeIf { state.pageError == null } ?: surface).nudgedForBar()
}

/** The same color with no nudge, for the background the page sits on. */
private fun peekPageColor(session: PageSession, surface: Color): Color {
    val state = session.viewModel.state.value
    return state.siteThemeColor.takeIf { state.pageError == null } ?: surface
}

private fun peekBar(
    pages: BrowserPages,
    page: OpenPage,
    lock: PrivateTabLock.State,
    privateTitle: String,
): PeekBar {
    // A locked private page keeps its address to itself as it slides in.
    if (lock.isLocked(page.privateProfile?.let { page.id })) return PeekBar(url = "", title = privateTitle)
    val state = pages.session(page.id)?.viewModel?.state?.value
    return PeekBar(
        url = page.url,
        title = page.title,
        canGoBack = state?.canStepBack == true || page.openerId != null,
        canGoForward = state?.canGoForward == true,
    )
}

/**
 * Every live page's view, one above the other. The page on screen sits in
 * place and its neighbours right beside it, so a swipe moves real pages. They
 * all stay in the same composition: finishing a swipe only changes who sits
 * where, so a page never reloads and nothing flashes.
 */
@Composable
private fun PageStack(
    pages: BrowserPages,
    active: PageSession,
    /** The screen's page requests, shared with the long-press menu outside the stack. */
    requests: BrowserPageRequests,
    /** The page itself is on screen, not covered by the tab overview. */
    pageVisible: Boolean,
    offset: () -> Float,
    gap: Float,
    offersNewPage: Boolean,
    blockingSettings: ContentBlockingSettings,
    consentBundle: String?,
    forceDark: Boolean,
    forceDarkSchedule: ForceDarkSchedule,
    onActiveScroll: (scrollY: Int, userDriven: Boolean) -> Unit,
    onActivePageStarted: () -> Unit,
    liftsLinks: Boolean,
    onHitLongPress: (BrowserHitMenu, Offset?, de.kjell.zencompanion.ui.browser.LinkLift?) -> Unit,
    onPullRefresh: (PageSession) -> Unit,
    splitUi: SplitUiState,
    activeSplit: OpenSplit?,
    startingSplitId: String?,
    splitInsets: SplitLayoutInsets,
    splitLayout: SplitCardLayout?,
    splitFlight: SplitFlight?,
    /** The panes are plainly on screen, so their bar grounds may read their colours. */
    splitGlowReads: Boolean,
    /** 0 with the active split bar full, 1 folded into its pill. */
    activeBarMini: Float,
    reduceMotion: Boolean,
    onSplitPaneTouched: (String) -> Unit,
    onUnlockPage: (PageSession) -> Unit,
    picker: @Composable () -> Unit,
    onSwap: () -> Unit,
    onEqualSize: () -> Unit,
    onSeparate: () -> Unit,
    onPullShut: (SplitPane) -> Unit,
    onRatioCommit: (Float) -> Unit,
    onSwapSnapshotAppear: () -> Unit,
) {
    val context = LocalContext.current
    val openPages by pages.store.pages.collectAsState()
    val switchingOrder by pages.store.switchingOrder.collectAsState()
    val sortOrder by pages.store.sortOrder.collectAsState()
    val splitsNow by pages.store.splits.collectAsState()
    val lock by PrivateTabLock.state.collectAsState()
    val besideTabs by pages.store.besideTabs.collectAsState()
    val (previous, next) = remember(openPages, switchingOrder, besideTabs, sortOrder, splitsNow, active.id) { pages.store.neighbours() }
    val previousId = previous?.id
    val nextId = next?.id
    val currentActive by rememberUpdatedState(active)
    val splitTouchCallback = rememberUpdatedState(onSplitPaneTouched)
    val displayCornerPx = rememberDisplayCornerPx()
    // A locked page's questions wait until it is open again, and all of them
    // while the link sheet is up: they would lie over it.
    if (!pages.isCovered) BrowserPromptDialogs(active.takeUnless { lock.isLocked(it.privateLockId) }, requests)
    // A video on the whole display takes Back first. Composed here, inside the
    // screen's later part, so it outranks the browser's own back handling.
    // While the spaces are open, Back is theirs.
    BackHandler(enabled = requests.isFullscreen && LocalSpacesDrawer.current?.isOpen != true) {
        requests.exitFullscreen()
    }
    // Another page came forward, such as a link from another app.
    LaunchedEffect(active.id, pages.isCovered) { requests.exitFullscreen() }
    // While that video plays, leaving the app may enter Picture in Picture.
    // Never for a private page while the lock is on: a PiP window is the
    // system's, above any cover, and would keep showing the video.
    val pipAllowed = !(lock.enabled && active.isPrivate)
    LaunchedEffect(requests.isFullscreen, pipAllowed) {
        PictureInPicture.fullscreenChanged(requests.isFullscreen && pipAllowed)
    }
    DisposableEffect(Unit) {
        // The screen leaving ends the video's full screen with it.
        onDispose { PictureInPicture.fullscreenChanged(false) }
    }
    val pageCorners = RoundedCornerShape(28.dp)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val densityValue = density.density
        val screenDp = Size(maxWidth.value, maxHeight.value)
        val sideBySide = screenDp.width > screenDp.height
        val splitShowing = activeSplit != null || startingSplitId != null
        val controller = splitUi.controller
        val morphPane = splitUi.morphPane
        val morphProgress = splitUi.morphProgress
        val morphTarget = Rect(0f, 0f, screenDp.width, screenDp.height)
        val geo = SplitGeometry(
            size = screenDp,
            ratio = controller.shownRatio,
            sideBySide = sideBySide,
            gap = SplitStyle.gap * (1f - controller.closeShut),
            morphPane = morphPane,
            morphProgress = morphProgress,
            morphTarget = morphTarget,
        )
        val screenRadiusDp = if (densityValue > 0f) displayCornerPx / densityValue else 0f
        val activeState by active.viewModel.state.collectAsState()
        // Read on every pass: read only while a page has no color of its own,
        // it shifts the composition once the color arrives, and every page
        // below is built anew, loading again from the top.
        val pageSurface = MaterialTheme.colorScheme.surface
        val morphBackground = activeState.siteThemeColor?.takeIf { activeState.pageError == null }
            ?: if (active.isPrivate) PrivatePageDark else pageSurface
        val layoutForSwipe = splitLayout ?: SplitCardLayout(
            screen = screenDp,
            top = splitInsets.top,
            leading = splitInsets.left,
            trailing = splitInsets.right,
        )
        val flightFrames = if (
            splitFlight != null && activeSplit != null && morphPane == null && splitLayout != null
        ) {
            splitLayout.flightFrames(controller.shownRatio, splitFlight, screenRadiusDp)
        } else {
            null
        }
        val aroundTabs = remember(openPages, switchingOrder, besideTabs, sortOrder, splitsNow, active.id) {
            pages.store.neighbourTabs()
        }
        val fromSplit = splitShowing
        val previousPreview = aroundTabs.first?.takeIf { fromSplit || it.isSplit }
        val nextPreview = aroundTabs.second?.takeIf { fromSplit || it.isSplit }
        val swipeSpanPx = screenDp.width * densityValue + gap
        SideEffect {
            if (splitShowing) {
                controller.size = screenDp
                controller.sideBySide = sideBySide
            }
        }

        Box(Modifier.fillMaxSize()) {
        // What waits past the last page: the tab switcher's fog, the same a new
        // tab shows once it is there, so pulling one in is no colour change (iOS
        // `newPagePeek`). It grows up as the finger pulls it in.
        if (offersNewPage) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val step = size.width + gap
                        val progress = (-offset() / step).coerceIn(0f, 1f)
                        scaleX = 0.9f + 0.1f * progress
                        scaleY = scaleX
                        translationX = (1f - progress) * size.width * 0.3f
                        alpha = if (offset() < 0f) 0.45f + 0.55f * progress else 0f
                        shape = pageCorners
                        clip = true
                    }
                    // Drifts only while it is pulled in; hidden, it costs no frames.
                    .nebelwaldBackground(drifts = { offset() < 0f }),
            )
        }
        // Whole tabs sliding in beside the page, as pictures. A split card is
        // drawn composite; when leaving or reaching a split every tab beside
        // it is such a picture. Drawn behind the live page/split.
        if (previousPreview != null) {
            SplitSwipePreview(
                tab = previousPreview,
                pages = pages,
                layout = layoutForSwipe,
                corner = screenRadiusDp,
                offsetX = { offset() - swipeSpanPx },
                underStatusBar = !splitShowing,
            )
        }
        if (nextPreview != null) {
            SplitSwipePreview(
                tab = nextPreview,
                pages = pages,
                layout = layoutForSwipe,
                corner = screenRadiusDp,
                offsetX = { offset() + swipeSpanPx },
                underStatusBar = !splitShowing,
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = if (splitShowing) offset() else 0f },
        ) {
        // The split is black between the panes; otherwise this layer is clear
        // and the ordinary page colours show exactly as before. On its way to
        // or from the tab switcher only its rounded card is black.
        if (splitShowing && flightFrames == null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            )
        }
        if (flightFrames != null && splitFlight != null) {
            val visible = flightFrames.frames.visible
            val outerRadii = SplitPaneRadii(
                topLeading = flightFrames.outer,
                bottomLeading = flightFrames.outer,
                bottomTrailing = flightFrames.outer,
                topTrailing = flightFrames.outer,
            )
            val outerShape = SplitPaneShape(outerRadii)
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Transparent),
            )
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (visible.left * densityValue).roundToInt(),
                            (visible.top * densityValue).roundToInt(),
                        )
                    }
                    .size(
                        visible.width.coerceAtLeast(0f).dp,
                        visible.height.coerceAtLeast(0f).dp,
                    )
                    .shadow(
                        elevation = (20f * splitFlight.lift).coerceAtLeast(0f).dp,
                        shape = outerShape,
                        clip = false,
                    )
                    .background(Color.Black, outerShape),
            )
        }
        if (splitShowing && morphPane != null && morphProgress > 0f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(morphBackground.copy(alpha = morphBackground.alpha * morphProgress.coerceIn(0f, 1f))),
            )
        }

        for (session in pages.live) {
            key(session.id) {
                // The download question is only shown on the page on screen: the
                // active page stays composed behind the tab overview, so being the
                // active tab is not enough while something covers it. Both halves of
                // a split are on screen together.
                val sessionOnScreen = pageVisible && (
                    session.id == active.id ||
                        (splitShowing && (
                            session.id == activeSplit?.firstId ||
                                session.id == activeSplit?.secondId ||
                                session.id == startingSplitId
                            ))
                    )
                SideEffect { session.onScreen = sessionOnScreen }
                val viewModel = session.viewModel
                val state by viewModel.state.collectAsState()
                val splitSide: SplitPane? = when {
                    activeSplit != null -> activeSplit.sideOf(session.id)
                    startingSplitId != null && session.id == startingSplitId -> SplitPane.FIRST
                    else -> null
                }
                val pane = splitShowing && splitSide != null
                val side = splitSide
                val fit = if (pane && side != null && flightFrames != null) {
                    flightFrames.frames.paneFit(side, geo.paneFrame(side), sideBySide)
                } else {
                    null
                }
                val frame = if (pane && side != null) {
                    fit?.frame ?: geo.paneFrame(side)
                } else {
                    Rect.Zero
                }
                val window = fit?.window
                val morphing = pane && morphPane == side
                val expanding = if (morphing) morphProgress.coerceIn(0f, 1f) else 0f
                val closingPane = pane && side != null && controller.closingPane == side
                val closeProgress = controller.closeProgress
                val armed = controller.armed
                val armedAmount by animateFloatAsState(
                    targetValue = if (pane && armed) 1f else 0f,
                    animationSpec = if (reduceMotion) {
                        snap()
                    } else {
                        spring(dampingRatio = 0.62f, stiffness = springStiffness(0.28))
                    },
                    label = "splitPaneArmed",
                )
                val unarmedScale = if (closingPane) 1f - SplitStyle.closeScale * closeProgress else 1f
                val armedScaleTarget = if (closingPane) SplitStyle.closeArmedScale else 1f
                val armedScale = if (pane) unarmedScale + (armedScaleTarget - unarmedScale) * armedAmount else 1f
                val radii = if (pane && side != null) {
                    if (flightFrames != null && splitLayout != null) {
                        splitLayout.radii(
                            side,
                            outer = flightFrames.outer,
                            inner = SplitStyle.innerCorner,
                        )
                    } else {
                        SplitStyle.paneRadii(side, sideBySide, screenRadiusDp, expansion = expanding)
                    }
                } else {
                    SplitPaneRadii()
                }
                val activeIndicator = activeSplit != null && session.id == active.id
                val paneShape = SplitPaneShape(radii, window)
                val anchorX = if (sideBySide) {
                    if (side == SplitPane.FIRST) 1f else 0f
                } else {
                    0.5f
                }
                val anchorY = if (sideBySide) {
                    0.5f
                } else {
                    if (side == SplitPane.FIRST) 1f else 0f
                }
                val baseTop = if (sideBySide || side == SplitPane.FIRST) splitInsets.top else 0f
                val barAtTop = pane && !sideBySide && side == SplitPane.FIRST
                val baseLeading = if (sideBySide && side == SplitPane.FIRST) splitInsets.left else 0f
                val baseTrailing = if (sideBySide && side == SplitPane.SECOND) splitInsets.right else 0f
                val leading = baseLeading * (1f - expanding)
                val trailing = baseTrailing * (1f - expanding)
                val touchesBottom = !barAtTop && frame.bottom >= screenDp.height - 1f
                val baseClearance = if (startingSplitId != null) {
                    0f
                } else if (session.id != active.id) {
                    splitPageClearance(touchesBottom, true, splitInsets.navigation)
                } else {
                    lerpFloat(
                        splitPageClearance(touchesBottom, false, splitInsets.navigation),
                        splitPageClearance(touchesBottom, true, splitInsets.navigation),
                        activeBarMini,
                    )
                }
                val topBarHeight = if (barAtTop) baseClearance * (1f - expanding) else 0f
                val topInset = baseTop + (splitInsets.top - baseTop) * expanding + topBarHeight
                val clearance = (if (barAtTop) 0f else baseClearance * (1f - expanding)) +
                    splitInsets.singleClearance * expanding
                val contentSize = if (pane && side != null && activeSplit != null) {
                    splitPaneContentSize(side, geo, controller, morphPane)
                } else {
                    null
                }
                val dim = if (armed) SplitStyle.closeArmedDim else SplitStyle.closeDim * closeProgress
                val blur = if (closingPane) {
                    if (armed) SplitStyle.closeArmedBlur else SplitStyle.closeBlur * closeProgress
                } else {
                    0f
                }
                val blurModifier = if (
                    pane && !reduceMotion && closingPane && blur > 0f &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ) {
                    Modifier.blur(blur.dp)
                } else {
                    Modifier
                }
                val paneBackground = state.siteThemeColor?.takeIf { state.pageError == null }
                    ?: if (session.isPrivate) PrivatePageDark else pageSurface
                // A new page with nothing loaded in it yet: its view stays clear
                // so the Nebelwald backdrop shows through, as on iOS. A popup
                // stays opaque even while its address is empty: a script can
                // write content into it without ever giving it a URL.
                val emptyPage = !session.isPrivate && !session.openedAsPopup && session.isBlank(state)

                // The page draws as a native child view and ignores
                // Compose's shaped clip: clip the view itself to the flight
                // window so the panes shrink into their card without the full
                // pages showing around it.
                val currentView = session.pageView
                SideEffect {
                    val view = currentView
                    if (view != null) {
                        val windowRect = window
                        if (pane && flightFrames != null && windowRect != null) {
                            val d = densityValue
                            val left = ((windowRect.left - leading) * d).roundToInt()
                            val top = ((windowRect.top - topInset) * d).roundToInt()
                            val right = ((windowRect.right - leading) * d).roundToInt()
                            val bottom = ((windowRect.bottom - topInset) * d).roundToInt()
                            val clip = android.graphics.Rect(
                                left.coerceIn(0, view.width),
                                top.coerceIn(0, view.height),
                                right.coerceIn(0, view.width),
                                bottom.coerceIn(0, view.height),
                            )
                            if (clip.width() <= 0 || clip.height() <= 0) {
                                view.clipBounds = android.graphics.Rect(0, 0, 0, 0)
                            } else if (view.clipBounds != clip) {
                                view.clipBounds = clip
                            }
                        } else if (view.clipBounds != null) {
                            view.clipBounds = null
                        }
                    }
                }

                val halfLocked = pane && lock.isLocked(session.privateLockId)
                val lockedTitle = stringResource(R.string.kept_private_tab)
                val hostModifier = if (pane && side != null) {
                    Modifier
                        .offset {
                            IntOffset(
                                (frame.left * densityValue).roundToInt(),
                                (frame.top * densityValue).roundToInt(),
                            )
                        }
                        .size(frame.width.coerceAtLeast(0f).dp, frame.height.coerceAtLeast(0f).dp)
                        .graphicsLayer {
                            scaleX = armedScale
                            scaleY = armedScale
                            transformOrigin = TransformOrigin(anchorX, anchorY)
                        }
                        .zIndex(if (morphing) 2f else 0f)
                        .semantics {
                            contentDescription = if (halfLocked) {
                                lockedTitle
                            } else {
                                pages.store.page(session.id)?.title ?: state.currentTitle
                            }
                            if (activeIndicator) selected = true
                            isTraversalGroup = true
                        }
                        // Passive observation: Initial pass, never consumed, so
                        // the page underneath gets the very first touch too.
                        .pointerInput(side) {
                            awaitPointerEventScope {
                                var fired = false
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val down = event.changes.any { !it.previousPressed && it.pressed }
                                    if (!fired && down) {
                                        fired = true
                                        if (
                                            controller.closingPane == null &&
                                            splitUi.morphPane == null &&
                                            !controller.closing
                                        ) {
                                            splitTouchCallback.value(session.id)
                                        }
                                    }
                                    if (event.changes.none { it.pressed }) fired = false
                                }
                            }
                        }
                } else {
                    val sessionTab = remember(session.id, openPages, splitsNow) {
                        pages.store.tabContaining(session.id)
                    }
                    // In a split, other tabs are previews behind the live panes;
                    // beside a normal page a split neighbour is previewed too.
                    val hiddenForSwipe = (splitShowing && activeSplit != null) ||
                        (activeSplit == null && sessionTab?.isSplit == true)
                    Modifier
                        .fillMaxSize()
                        // A page behind a split (a separated half, or one left
                        // behind by a new split) keeps the single-page layout
                        // frame so its card picture is taken at the right size.
                        .then(
                            if (splitShowing) {
                                Modifier.padding(
                                    top = splitInsets.top.coerceAtLeast(0f).dp,
                                    bottom = splitInsets.singleClearance.coerceAtLeast(0f).dp,
                                )
                            } else {
                                Modifier
                            },
                        )
                        .graphicsLayer {
                            val step = size.width + gap
                            translationX = when (session.id) {
                                active.id -> if (hiddenForSwipe) size.width * 3 else offset()
                                previousId -> if (hiddenForSwipe) size.width * 3 else offset() - step
                                nextId -> if (hiddenForSwipe) size.width * 3 else offset() + step
                                // Kept alive, out of sight.
                                else -> size.width * 3
                            }
                            alpha = if (hiddenForSwipe) 0f else 1f
                            // Rounded like the screen while it slides off towards a new
                            // page, or comes back from one.
                            val leaving = offersNewPage && session.id == active.id && offset() < 0f && !splitShowing ||
                                session.id == previousId && offset() > 0f && offset() < step &&
                                active.isBlank(active.viewModel.state.value)
                            shape = if (leaving) pageCorners else RectangleShape
                            clip = leaving
                        }
                }

                val neighbourLocked = !pane && session !== active && lock.isLocked(session.privateLockId)
                Box(hostModifier) {
                    Box(
                        if (pane) {
                            Modifier
                                .matchParentSize()
                                // Clipped after the blur: blurred inside the
                                // pane's own corners, never cut square at its
                                // sides with softer corners than the dim.
                                .clip(paneShape)
                                .then(blurModifier)
                                // TalkBack reads nothing of a locked half; its
                                // unlock button is on the cover above this.
                                .then(if (halfLocked) Modifier.clearAndSetSemantics { } else Modifier)
                        } else {
                            Modifier.fillMaxSize()
                        },
                    ) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .background(if (pane) paneBackground else Color.Transparent),
                        )
                        // A locked private page beside this one shows nothing of its
                        // site while it slides in: only its dark surface.
                        if (!pane && session !== active) {
                            session.shot?.let { shot ->
                                Image(
                                    bitmap = shot,
                                    contentDescription = null,
                                    contentScale = ContentScale.FillWidth,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Box(
                            when {
                                !pane -> Modifier.fillMaxSize()
                                contentSize != null -> Modifier
                                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                                    .size(
                                        contentSize.width.coerceAtLeast(0f).dp,
                                        contentSize.height.coerceAtLeast(0f).dp,
                                    )
                                    .padding(
                                        start = leading.dp,
                                        top = topInset.dp,
                                        end = trailing.dp,
                                        bottom = clearance.dp,
                                    )
                                else -> Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = leading.dp,
                                        top = topInset.dp,
                                        end = trailing.dp,
                                        bottom = clearance.dp,
                                    )
                            },
                        ) {
                            key(session.pageViewGeneration) {
                                MiniBrowserPageView(
                                    // A preview that became this page brings its view.
                                    // The session lets go of it: a sleeping page must
                                    // not hold on to the screen it was last on.
                                    holder = remember {
                                        val brought = session.viewHolder
                                        session.viewHolder = null
                                        (brought?.movingInto(context) ?: MovablePageView())
                                            // "Keep tab" takes the link sheet's page along.
                                            .also { if (pages.isLinkSheet) session.viewHolder = it }
                                    },
                                    privateProfile = session.privateProfile,
                                    privateLockId = session.privateLockId,
                                    certificateExceptions = session.permissions,
                                    // A page that keeps crashing waits for Reload instead.
                                    initialUrl = if (state.pageError == BrowserPageError.CRASHED) {
                                        null
                                    } else {
                                        state.currentUrl.ifEmpty { session.startUrl }.ifEmpty { null }
                                    },
                                    isAddressFocused = state.isAddressFocused,
                                    desktopSite = state.requestsDesktopSite,
                                    pageZoom = state.pageZoom,
                                    // A pane ends above the bar. One growing into a single
                                    // page reaches that page's height as it lands.
                                    barHidden = when {
                                        !pane -> splitInsets.barHidden.dp
                                        expanding > 0f -> (splitInsets.barHidden * expanding).dp
                                        else -> null
                                    },
                                    barTravel = splitInsets.barTravel.dp,
                                    pageThemeColor = state.siteThemeColor,
                                    emptyPage = emptyPage,
                                    savedHistory = { pages.takeHistory(session) },
                                    canOfferApps = sessionOnScreen && !lock.isLocked(session.privateLockId) && pages.peek == null,
                                    allowPopupAppRedirect = session.allowPopupAppRedirect,
                                    takePopup = { session.pendingPopup.also { session.pendingPopup = null } },
                                    takeWakeLoad = { session.wakeLoad.also { session.wakeLoad = null } },
                                    onPageViewCreated = { view ->
                                        session.pageView = view
                                        Extensions.frontChanged()
                                    },
                                    onPageViewReleased = { view ->
                                        pages.pageViewReleased(session, view)
                                    },
                                    onOpenPopup = { window, appOffer, allowRedirect ->
                                        if (pages.isLinkSheet && window.isTappedLink && appOffer == null) {
                                            // A link that wants a new tab: the sheet has none.
                                            session.openPopupInPlace(window, allowRedirect)
                                        } else {
                                            pages.capture(session)
                                            pages.open(null, openerId = session.id, popup = window, appOffer = appOffer)
                                                .allowPopupAppRedirect = allowRedirect
                                        }
                                    },
                                    onCloseWindow = { pages.closePage(session.id) },
                                    onBlockedPopup = { url ->
                                        // "Open anyway" opens it like a window would: a page
                                        // of its own, still opened from this one.
                                        viewModel.onPopupBlocked(url) {
                                            pages.capture(session)
                                            pages.open(url, openerId = session.id)
                                        }
                                    },
                                    onBlockedRedirect = { url ->
                                        // "Open anyway" sends this page there, as the app's
                                        // own load, so the next hop is the page's business.
                                        viewModel.onRedirectBlocked(url) {
                                            session.pageView?.let { view ->
                                                AppLoadClock.mark(view)
                                                view.loadUrl(url)
                                            }
                                        }
                                    },
                                    onExternalAppRequested = { appLabel, open ->
                                        viewModel.onExternalAppRequested(appLabel, open)
                                    },
                                    onHitLongPress = onHitLongPress,
                                    liftsLinks = liftsLinks,
                                    onPageLoaded = { pages.pageLoaded(session) },
                                    onPageDrawn = { session.paintCount++ },
                                    onPullRefresh = { onPullRefresh(session) },
                                    // A sheet, the reader, find or an error panel owns the
                                    // gestures over the page, and so does a full-screen video.
                                    pullToRefreshEnabled = !state.isAddressFocused &&
                                        !state.findVisible &&
                                        state.readerArticle == null &&
                                        state.pageError == null &&
                                        !requests.isFullscreen,
                                    onLoadingChange = { loading ->
                                        viewModel.onLoadingChange(loading)
                                        if (loading) {
                                            // They were for the page before.
                                            session.laterShots?.cancel()
                                        } else {
                                            session.reloadScroll?.let { position ->
                                                session.reloadScroll = null
                                                // The scroll clamps to the new page height
                                                // itself, so a shorter document is safe.
                                                session.pageView?.post { session.pageView?.scrollPageTo(position) }
                                            }
                                            pages.captureLoaded(session)
                                        }
                                    },
                                    onSiteThemeColorChange = viewModel::onSiteThemeColorChange,
                                    onCurrentUrlChange = { url ->
                                        viewModel.onCurrentUrlChange(url)
                                        pages.pageAddressChanged(session)
                                    },
                                    onCanGoBackChange = viewModel::onCanGoBackChange,
                                    onCanGoForwardChange = viewModel::onCanGoForwardChange,
                                    onTextInputChange = viewModel::onAddressTextChange,
                                    onTitleChange = { title ->
                                        viewModel.onCurrentTitleChange(title)
                                        pages.pageTitleChanged(session)
                                    },
                                    onProgressChange = viewModel::onProgressChange,
                                    onPageStarted = {
                                        // A load started is not a document yet: a failed one
                                        // leaves the page before it on screen when the reader
                                        // goes back, so its translation ends at the commit
                                        // (see `onDocumentCommitted`), not here.
                                        viewModel.onShowingOriginalChange(session.blocker.showingOriginal)
                                        viewModel.clearPageError()
                                        if (session === currentActive) onActivePageStarted()
                                    },
                                    onDocumentCommitted = { loadedUnderCertificateException ->
                                        // A certificate the reader went past loaded this
                                        // document: the bar keeps saying so only for it.
                                        viewModel.onDocumentCommitted(loadedUnderCertificateException)
                                        // A new document took the page: the old translation
                                        // went with it. A document of another site ends the
                                        // tab's memory of translating the last one too.
                                        session.translation.reset(host = session.pageView?.url?.let { pageHost(it) })
                                    },
                                    onLoadFailed = viewModel::onPageLoadFailed,
                                    onRendererGone = { url ->
                                        viewModel.onLoadingChange(false)
                                        // The page's own files went with its renderer.
                                        requests.pageLeft(session.id)
                                        // Still this session's view, so its document is the
                                        // one that died: the translator ends with it.
                                        if (!pages.rendererGone(session)) {
                                            viewModel.onPageLoadFailed(
                                                BrowserPageError.CRASHED,
                                                url ?: state.currentUrl,
                                            )
                                        }
                                    },
                                    onLinkUnavailable = viewModel::onLinkUnavailable,
                                    requests = remember(session.id) { requests.forSession(session) },
                                    onScrollChange = { scrollY, userDriven ->
                                        if (session === currentActive) onActiveScroll(scrollY, userDriven)
                                    },
                                    onFindResult = { current, total ->
                                        viewModel.setFindProgress(if (total > 0) "$current/$total" else null)
                                    },
                                    blocker = session.blocker,
                                    consentBundle = consentBundle,
                                    blockingSettings = blockingSettings,
                                    blockingReload = session.blockingReload,
                                    forceDark = forceDark,
                                    forceDarkSchedule = forceDarkSchedule,
                                    // A finished document may be translated on its own; a
                                    // route inside it may tell the translator to look again.
                                    // A page the reader is not looking at waits until its
                                    // tab comes on screen: only that page may translate on
                                    // its own, and only it can show the download question.
                                    // The tab overview and the reader cover this page too.
                                    onDocumentLoaded = { url ->
                                        autoTranslationTrigger(context, session, url)?.let { trigger ->
                                            session.translation.autoTranslate(
                                                allowDownloadPrompt = pageVisible && pages.active === session,
                                                trigger = trigger,
                                            )
                                        }
                                    },
                                    onRouteChange = { url ->
                                        session.translation.routeChanged(
                                            autoTranslationTrigger(context, session, url),
                                            allowDownloadPrompt = pageVisible && pages.active === session,
                                        )
                                    },
                                    onTouchDown = if (pane) {
                                        {
                                            if (
                                                controller.closingPane == null &&
                                                splitUi.morphPane == null &&
                                                !controller.closing
                                            ) {
                                                splitTouchCallback.value(session.id)
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                        // A split pane's bar or resting pill floats over the same
                        // milky ground the ordinary page's bar has, tinted by the
                        // rows of its own page right above it. Drawn over the page:
                        // while the handle is dragged the page is laid out taller
                        // than its pane and would cover the ground.
                        if (pane && (topBarHeight > 0f || clearance > 0f)) {
                            SplitPaneGround(
                                pageId = session.id,
                                isPrivate = session.isPrivate,
                                // Not while the pane is dimmed, flying or swapped:
                                // the last cast stays until it rests again.
                                reads = splitGlowReads && flightFrames == null && morphPane == null &&
                                    splitUi.swapSnapshot == null &&
                                    controller.closingPane == null && !controller.closing,
                                // Its own page's: beside a private half the
                                // other one keeps the app's light bar.
                                dark = session.isPrivate || LocalZenColors.current.isDark,
                                modifier = Modifier
                                    .align(if (barAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(if (barAtTop) topInset.dp else clearance.dp),
                            )
                        }
                    }

                    if (neighbourLocked && !pane) {
                        Box(Modifier.fillMaxSize().background(PrivatePageDark))
                    }

                    if (pane && side != null) {
                        // Neither shows, nor is read out, on a locked half.
                        if (
                            state.readerArticle != null && !halfLocked &&
                            (session.id == active.id || expanding > 0.001f)
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .padding(
                                        start = leading.dp,
                                        top = topInset.dp,
                                        end = trailing.dp,
                                        bottom = clearance.dp,
                                    ),
                            ) {
                                MiniBrowserReader(
                                    article = state.readerArticle!!,
                                    onClose = viewModel::closeReader,
                                )
                            }
                        }
                        if (session.isPrivate && session.isBlank(state)) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .padding(
                                        start = leading.dp,
                                        top = topInset.dp,
                                        end = trailing.dp,
                                        bottom = clearance.dp,
                                    ),
                            ) {
                                PrivatePageNote()
                            }
                        }
                        state.pageError?.takeUnless { halfLocked }?.let { error ->
                            val failedUrl = state.failedUrl
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .padding(
                                        start = leading.dp,
                                        top = topInset.dp,
                                        end = trailing.dp,
                                        bottom = clearance.dp,
                                    ),
                            ) {
                                BrowserErrorPanel(
                                    error = error,
                                    host = pageHost(failedUrl) ?: addressDisplay(failedUrl),
                                    isLoading = state.isLoading,
                                    onRetry = {
                                        if (error == BrowserPageError.CRASHED) viewModel.clearPageError()
                                        session.pageView?.let { view ->
                                            if (loadsInPage(failedUrl)) {
                                                AppLoadClock.mark(view)
                                                view.loadUrl(failedUrl)
                                            } else if (!openURLExternally(context, Uri.parse(failedUrl))) {
                                                viewModel.onLinkUnavailable()
                                            }
                                        }
                                    },
                                    onVisitAnyway = onVisitAnyway@{
                                        val target = failedUrl
                                        if (error == BrowserPageError.HTTPS_UNAVAILABLE) {
                                            pageHost(target)?.let(HttpsOnly::allow)
                                            HttpsOnly.downgrade(target)?.let { url ->
                                                session.pageView?.let { view ->
                                                    if (loadsInPage(url)) {
                                                        AppLoadClock.mark(view)
                                                        view.loadUrl(url)
                                                    } else if (!openURLExternally(context, Uri.parse(url))) {
                                                        viewModel.onLinkUnavailable()
                                                    }
                                                }
                                            }
                                            return@onVisitAnyway
                                        }
                                        pageHost(target)?.let { session.permissions.trustCertificate(it) }
                                        Engine.forgetCertificates()
                                        session.pageView?.let { view ->
                                            if (loadsInPage(target)) {
                                                AppLoadClock.mark(view)
                                                view.loadUrl(target)
                                            } else if (!openURLExternally(context, Uri.parse(target))) {
                                                viewModel.onLinkUnavailable()
                                            }
                                        }
                                    },
                                )
                            }
                        }
                        val paneLocked = lock.isLocked(session.privateLockId)
                        if (paneLocked) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clip(paneShape)
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent().changes.forEach { it.consume() }
                                            }
                                        }
                                    },
                            )
                            PrivatePageCover(
                                contentPadding = PaddingValues(
                                    start = leading.dp,
                                    top = topInset.dp,
                                    end = trailing.dp,
                                    bottom = clearance.dp,
                                ),
                                onUnlock = { onUnlockPage(session) },
                            )
                        }
                        // On its way to its card a private half already is the card.
                        val flightCover = splitFlight?.cover?.toFloat() ?: 0f
                        if (session.isPrivate && !paneLocked && flightCover > 0f) {
                            PrivatePageCover(
                                Modifier.matchParentSize().clip(paneShape).graphicsLayer { alpha = flightCover },
                            )
                        }
                        if (closingPane) {
                            val alpha = dim.coerceIn(0f, 1f)
                            if (alpha > 0f) {
                                Box(
                                    Modifier
                                        .matchParentSize()
                                        .clip(paneShape)
                                        .background(Color.Black.copy(alpha = alpha)),
                                )
                            }
                        }
                        if (
                            activeIndicator &&
                            controller.closingPane == null &&
                            splitUi.morphPane == null &&
                            flightFrames == null
                        ) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .drawBehind {
                                        val path = buildPanePath(
                                            size = size,
                                            radii = radii,
                                            window = null,
                                            density = this,
                                        )
                                        drawPath(
                                            path = path,
                                            color = Color.White.copy(alpha = SplitStyle.outlineOpacity),
                                            style = Stroke(width = SplitStyle.outlineWidth.dp.toPx()),
                                        )
                                    },
                            )
                        }
                    }
                }
            }
        }

        if (startingSplitId != null) {
            val frame = geo.paneFrame(SplitPane.SECOND)
            val pickerShape = SplitPaneShape(
                SplitStyle.paneRadii(SplitPane.SECOND, sideBySide, screenRadiusDp),
            )
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (frame.left * densityValue).roundToInt(),
                            (frame.top * densityValue).roundToInt(),
                        )
                    }
                    .size(frame.width.coerceAtLeast(0f).dp, frame.height.coerceAtLeast(0f).dp)
                    .splitPickerSqueeze(controller, sideBySide, reduceMotion)
                    .clip(pickerShape)
                    .semantics { isTraversalGroup = true },
            ) {
                Box(Modifier.fillMaxSize()) { picker() }
            }
        }

        if (splitShowing) {
            SplitHandle(
                controller = controller,
                geo = geo,
                modifier = Modifier.fillMaxSize(),
                flight = splitFlight,
                cardLayout = splitLayout,
                screenRadius = screenRadiusDp,
                hasSecondPane = activeSplit != null,
                morphPane = splitUi.morphPane,
                morphProgress = splitUi.morphProgress,
                reduceMotion = reduceMotion,
                onSwap = onSwap,
                onEqualSize = onEqualSize,
                onSeparate = onSeparate,
                onPullShut = onPullShut,
                onRatioCommit = onRatioCommit,
            )
        }

        // The pictures lie above the lock's covers: once a half is locked they
        // are gone at once, also in the middle of the leap.
        val swapLocked = activeSplit != null && listOf(activeSplit.firstId, activeSplit.secondId).any { id ->
            lock.isLocked(pages.session(id)?.privateLockId)
        }
        splitUi.swapSnapshot?.takeIf { it.splitId == activeSplit?.id && !swapLocked }?.let { snapshot ->
            SplitSwapFlight(
                snapshot = snapshot,
                geo = geo,
                progress = splitUi.swapSlide,
                modifier = Modifier.fillMaxSize().zIndex(3f),
                screenRadius = screenRadiusDp,
                reduceMotion = reduceMotion,
                onAppear = onSwapSnapshotAppear,
            )
        }
        }
        }
    }
}

// MARK: - Page keyboard

/**
 * One whole tab as a picture beside the page while the bar is swiped: a split
 * as its composite card (both halves and the handle), a private tab as its
 * cover, otherwise the page's shot on its own colour. [offsetX] slides the
 * whole tab in pixels. Measured by the screen, whatever part of it the box has.
 */
@Composable
private fun SplitSwipePreview(
    tab: OpenTab,
    pages: BrowserPages,
    layout: SplitCardLayout,
    corner: Float,
    offsetX: () -> Float,
    /** The box starts below the status bar, as a single page's does. */
    underStatusBar: Boolean,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
) {
    val density = LocalDensity.current.density
    val page = layout.page
    if (page.width <= 0f || page.height <= 0f) return
    val surface = MaterialTheme.colorScheme.surface
    val session = remember(tab.primary.id) { pages.session(tab.primary.id) }
    val state = session?.viewModel?.state?.collectAsState()?.value
    val split = tab.split
    val boxTop = if (underStatusBar) page.top else 0f
    Box(modifier.fillMaxSize()) {
        if (tab.isSplit && split != null) {
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (page.left * density + offsetX()).roundToInt(),
                            ((page.top - boxTop) * density).roundToInt(),
                        )
                    }
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(page.width.coerceAtLeast(1f).dp, page.height.coerceAtLeast(1f).dp)
                    .graphicsLayer { this.alpha = alpha },
            ) {
                SplitCardContent(
                    tab = tab,
                    pages = pages,
                    split = split,
                    layout = layout,
                    corner = corner,
                    expansion = 1f,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            val pageColor = if (tab.primary.isPrivate) {
                PrivatePageDark
            } else {
                state?.siteThemeColor?.takeIf { state?.pageError == null } ?: surface
            }
            Box(
                Modifier
                    .offset {
                        IntOffset(
                            (page.left * density + offsetX()).roundToInt(),
                            (-boxTop * density).roundToInt(),
                        )
                    }
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(
                        page.width.coerceAtLeast(1f).dp,
                        (page.height + page.top).coerceAtLeast(1f).dp,
                    )
                    .graphicsLayer { this.alpha = alpha }
                    .background(pageColor),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = page.top.coerceAtLeast(0f).dp),
                ) {
                    if (tab.primary.isPrivate) {
                        PrivatePageCover()
                    } else {
                        OpenPageShot(
                            page = tab.primary,
                            session = session,
                            surface = surface,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * What translates the page now at [url] without the reader asking, if anything
 * does: a web page, the site's own rule ("Always" or "Never translate"), the
 * switch in Settings, or the site this tab translated already.
 */
private fun autoTranslationTrigger(
    context: Context,
    session: PageSession,
    url: String,
): PageTranslationTrigger? {
    val host = pageHost(url) ?: return null
    return session.translation.autoTrigger(
        rule = session.translationRules.rule(host),
        autoEnabled = TranslationSettings.autoEnabled(context),
        url = url,
    )
}

/** Above the keys while a page's own field is focused: the way out of the
 *  page keyboard, since Android has no input accessory of its own. */
@Composable
private fun BoxScope.PageKeyboardDone(
    bottomInset: Dp,
    onClick: () -> Unit,
) {
    val zen = LocalZenColors.current
    FilledTonalIconButton(
        onClick = onClick,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = zen.lift,
            contentColor = zen.ink,
        ),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 20.dp, bottom = bottomInset)
            .size(44.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Check,
            contentDescription = stringResource(R.string.common_done),
            modifier = Modifier.size(20.dp),
        )
    }
}

// MARK: - Pin banner

@Composable
private fun PinBanner(
    state: MiniBrowserViewModel.State,
    allSpaces: List<ZenSpaces.ZenSpace>,
    context: Context,
    viewModel: MiniBrowserViewModel,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (viewModel.offersNormalSave) {
                    // The same control as the share sheet: the round pin/tab
                    // menu opens the per-save choice.
                    SaveKindMenuButton(
                        selected = state.saveKind,
                        onSelect = viewModel::selectPinSaveKind,
                        onMenuWillOpen = viewModel::onMenuWillOpen,
                        onMenuDidDismiss = viewModel::onMenuDidDismiss,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PushPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = stringResource(
                        if (state.saveKind == de.kjell.zencompanion.data.SaveKind.NORMAL) {
                            R.string.browser_normal
                        } else {
                            R.string.browser_pinned
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.width(12.dp))

            VerticalDivider(
                modifier = Modifier
                    .height(20.dp)
                    .width(1.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            )

            Spacer(Modifier.width(8.dp))

            PinDestinationPicker(
                spaces = allSpaces,
                selected = state.pinnedDestination,
                isSpaceMenuOpen = state.isSpaceMenuOpen,
                isFolderMenuOpen = state.isFolderMenuOpen,
                onSelect = { destination ->
                    Haptics.perform(context, Haptics.Kind.SELECTION)
                    viewModel.changePinDestination(destination)
                },
                onSpaceMenuOpenChange = viewModel::onSpaceMenuOpenChange,
                onFolderMenuOpenChange = viewModel::onFolderMenuOpenChange,
                onMenuWillOpen = viewModel::onMenuWillOpen,
                onMenuDidDismiss = viewModel::onMenuDidDismiss,
                hideFolders = state.hideFolders,
            )
        }
    }
}

@Composable
internal fun NoticeBanner(notice: MiniBrowserViewModel.Notice?) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = listOfNotNull(
                    notice?.message?.let { stringResource(it) },
                    notice?.detail?.let { stringResource(it) },
                ).joinToString(" "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * A short notice with one action, such as a blocked popup's "Open anyway".
 * Small and unobtrusive, like the other browser chrome notices, and generic
 * enough for a later "Open in Instagram?".
 */
@Composable
internal fun BrowserActionNoticeBanner(
    notice: BrowserActionNotice?,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (notice == null) return
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = notice.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            TextButton(onClick = onAction) {
                Text(
                    text = notice.actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * The browser's downloads: a file still arriving with its bar and its cancel,
 * one waiting for the save screen, or what came of it. It shows on whichever
 * page is in front, wherever the file came from.
 */
@Composable
private fun DownloadCapsule(tasks: List<DownloadTask>) {
    val summary = downloadSummary(tasks) ?: return
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = downloadTitle(summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 240.dp),
                    )
                    val fraction = summary.fraction
                    if (summary.state == DownloadState.Downloading && fraction != null) {
                        Text(
                            text = stringResource(
                                R.string.browser_download_percent,
                                downloadPercent(fraction) ?: 0,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (summary.state) {
                    DownloadState.Downloading -> {
                        val fraction = summary.fraction
                        if (fraction == null) {
                            // The server named no size: a bar would be a guess.
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 1.5.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            DownloadBar(fraction)
                        }
                    }
                    is DownloadState.Failed -> Text(
                        text = downloadFailureText(summary.reason),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                    else -> Unit
                }
            }
            if (summary.state == DownloadState.Downloading) {
                IconButton(
                    onClick = { summary.ids.forEach(BrowserDownloadCentre::cancel) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.browser_download_cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** A thin bar that fills as the bytes arrive. */
@Composable
private fun DownloadBar(fraction: Float) {
    Box(
        modifier = Modifier
            .width(160.dp)
            .height(3.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(3.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)),
        )
    }
}

@Composable
private fun downloadTitle(summary: DownloadSummary): String {
    val single = summary.count == 1
    return when (summary.state) {
        DownloadState.Downloading -> if (single) {
            stringResource(R.string.browser_download_started, summary.name)
        } else {
            stringResource(R.string.browser_download_started_many, summary.count)
        }
        DownloadState.ChoosingLocation -> if (single) {
            stringResource(R.string.browser_download_choose, summary.name)
        } else {
            stringResource(R.string.browser_download_choose_many, summary.count)
        }
        DownloadState.Saved -> if (single) {
            stringResource(R.string.browser_download_finished, summary.name)
        } else {
            stringResource(R.string.browser_download_finished_many, summary.count)
        }
        is DownloadState.Failed -> if (single) {
            stringResource(R.string.browser_download_failed, summary.name)
        } else {
            stringResource(R.string.browser_download_failed_many, summary.count)
        }
    }
}

@Composable
internal fun downloadFailureText(reason: DownloadFailure?): String = when (reason) {
    DownloadFailure.NETWORK -> stringResource(R.string.browser_download_reason_network)
    DownloadFailure.STORAGE -> stringResource(R.string.browser_download_reason_storage)
    DownloadFailure.SAVE, null -> stringResource(R.string.browser_download_reason_save)
}

// MARK: - Find bar

@Composable
private fun MiniBrowserFindBar(
    query: String,
    progress: String?,
    barColor: Color,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onClose: () -> Unit,
    /** Goes up each time Find is asked for again: the cursor comes back. */
    focusRequests: Int,
) {
    val zen = LocalZenColors.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    // The bar is composed each time Find on page opens: put the cursor in the
    // field with the keyboard up, as iOS's system find bar does.
    LaunchedEffect(focusRequests) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(zen.background)
            // The step buttons take the platform's 48 dp; half the air above
            // and below them keeps the strip at the height it had at 36 dp.
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 40.dp)
                .background(zen.lift, CircleShape)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = zen.ink),
                cursorBrush = SolidColor(zen.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                // The find bar's Search is the next match, and a hardware
                // keyboard's Enter is that same key. Answered before the field
                // so both keyboards step through the page alike.
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        val next = submitOnEnter(event.key, event.type == KeyEventType.KeyDown)
                        if (next) onNext()
                        next
                    },
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.browser_find_on_page),
                                style = MaterialTheme.typography.bodyLarge,
                                color = zen.ink.copy(alpha = 0.55f),
                            )
                        }
                        inner()
                    }
                },
            )
            if (progress != null) {
                Text(
                    text = progress,
                    style = MaterialTheme.typography.labelMedium,
                    color = zen.ink.copy(alpha = 0.6f),
                )
            }
        }

        FindStep(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.browser_find_previous), onPrevious)
        FindStep(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.browser_find_next), onNext)
        FindStep(Icons.Outlined.Close, stringResource(R.string.common_done), onClose)
    }
}

@Composable
private fun FindStep(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val zen = LocalZenColors.current
    // Material's icon button keeps the platform's 48 dp touch target around
    // the smaller visible circle.
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(shape = CircleShape),
        modifier = Modifier.size(36.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = zen.ink.copy(alpha = 0.75f),
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** How dark the page card goes while it stands back for the address. */
private const val RecededCardDim = 0.42f

/** The backdrop behind the receded card: a dark ground in either mode, so
 *  the status bar's glyphs go light on it and the address panel stands off it. */
private fun recededBackdropScrim(dark: Boolean) = if (dark) 0.55f else 0.62f

/** The menu behind a long press on Back or Forward, and what picking a page in it does. */
private fun navHistory(
    pages: BrowserPages,
    session: PageSession,
    state: MiniBrowserViewModel.State,
    entries: () -> List<PageHistoryEntry>,
) = NavHistory(
    entries = entries,
    isPrivate = session.isPrivate,
    onPress = { session.pageView?.renewState() },
    onPick = { entry ->
        when (val target = entry.target) {
            PageHistoryEntry.Target.Reveal -> goBackPastError(session.pageView, state, session.viewModel)
            is PageHistoryEntry.Target.Place -> {
                uncoverPage(session.pageView, state, session.viewModel)
                session.pageView?.goTo(target.index)
            }
            PageHistoryEntry.Target.Opener -> pages.closeToOpener(session.id)
        }
    },
)

/** The tab a link opened this one from, as one more page behind it. */
private fun openerEntry(
    pages: BrowserPages,
    id: String,
    lock: PrivateTabLock.State,
    privateTitle: String,
): PageHistoryEntry? {
    val page = pages.store.page(id) ?: return null
    val opener = page.openerId?.let(pages.store::page) ?: return null
    // A private page keeps its title and address to itself while it is locked,
    // and always in a normal tab: a blank private one can be turned into that.
    if (lock.isLocked(opener.privateProfile?.let { opener.id }) || (opener.isPrivate && !page.isPrivate)) {
        return PageHistoryEntry(PageHistoryEntry.Target.Opener, privateTitle, url = "")
    }
    return PageHistoryEntry(PageHistoryEntry.Target.Opener, opener.title, opener.url)
}

/** The failed load never replaced the page underneath: Back shows it again. */
private fun revealsPage(pageView: PageView?, state: MiniBrowserViewModel.State): Boolean =
    state.pageError != null &&
        browserErrorExit(pageView?.url, state.failedUrl, pageView?.canGoBack() == true) == BrowserErrorExit.REVEAL

/**
 * Back on a page behind the error panel. When the failed load never replaced
 * the page underneath, back first shows that page again, as on iOS, instead of
 * stepping history behind a panel that stays painted.
 */
private fun goBackPastError(pageView: PageView?, state: MiniBrowserViewModel.State, viewModel: MiniBrowserViewModel) {
    val reveals = revealsPage(pageView, state)
    if (reveals || pageView?.canGoBack() == true) uncoverPage(pageView, state, viewModel)
    if (!reveals) pageView?.goBack()
}

/**
 * Takes the error panel off before a step in history. A step within the same
 * document would not: no new document arrives.
 */
private fun uncoverPage(pageView: PageView?, state: MiniBrowserViewModel.State, viewModel: MiniBrowserViewModel) {
    if (state.pageError != null) viewModel.revealPage(pageView?.url.orEmpty(), pageView?.title)
}

/**
 * What the browser does for the private tab lock as things change (iOS
 * `PrivateLockEvents`): the tab switcher or a normal tab in front locks the
 * private ones; a locked page in front asks for the system prompt by itself once
 * each time it comes there; and while a private page fills the screen, the
 * system's Recents keeps no picture of it.
 */
@Composable
private fun PrivateLockEvents(
    pages: BrowserPages,
    session: PageSession?,
    showOverview: Boolean,
    pageFloats: Boolean,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.fragmentActivity() }
    val lock by PrivateTabLock.state.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val lockId = session?.privateLockId
    // The prompt outlives the effect that starts it: up to Android 10 its PIN
    // screen pauses the app, and that must not throw the answer away.
    val promptScope = rememberCoroutineScope()

    // Landed in the tab switcher: the private page locks. Not while it is
    // still on its way there, so a lock never cuts into that move.
    val overviewSettled = showOverview && !pageFloats
    // The spaces over the page lock it as well.
    val drawerOpen = LocalSpacesDrawer.current?.isOpen == true
    // On the way to the tab switcher: a prompt for the page goes.
    LaunchedEffect(showOverview) {
        if (showOverview) PrivateTabLock.cancelUnlockPrompt()
    }
    LaunchedEffect(overviewSettled, drawerOpen) {
        // A prompt tapped open on the way there does not hold the lock off.
        if (overviewSettled || drawerOpen) PrivateTabLock.lock(left = true)
    }
    // A split coming apart changes what is in front as well.
    val splits by pages.store.splits.collectAsState()
    val splitId = session?.let { front ->
        splits.firstOrNull { it.firstId == front.id || it.secondId == front.id }?.id
    }
    LaunchedEffect(session?.id, lockId, splitId) {
        PrivateTabLock.frontPageChanged(lockId, pages.frontTabLockIds())
    }

    // Each lock asks once. Leaving the app locks again, so coming back asks
    // anew; a prompt that only took the app from the front does not.
    var asked by remember { mutableStateOf<String?>(null) }
    val askKey = if (
        lock.isLocked(lockId) && !lock.manual && !showOverview && !pageFloats && !drawerOpen &&
        !pages.isCovered &&
        lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    ) {
        "$lockId-${lock.lockCount}"
    } else {
        null
    }
    LaunchedEffect(askKey) {
        val key = askKey ?: return@LaunchedEffect
        if (key == asked || activity == null) return@LaunchedEffect
        // Locked on the way into Recents, where the app stays resumed: the
        // prompt waits until the app is in front again. Not part of the key,
        // so the prompt's own dialog taking the front cannot call it off.
        PrivateTabLock.state.first { it.inFront }
        asked = key
        // The card has just grown into the page: the prompt comes after.
        delay(250)
        // Leaving the page or the app calls it off (`cancelUnlockPrompt`).
        session?.let { promptScope.launch { unlockFront(activity, pages, it) } }
    }

    // No picture of a private page in Recents while the lock is on, whichever
    // half of a split it is in.
    val frontIsPrivate = session?.isPrivate == true || (splitId != null && pages.frontTabIsPrivate())
    // On its way to the overview the page is still to be seen under its cover.
    val hidesFromRecents = lock.enabled && frontIsPrivate && (!showOverview || pageFloats)
    // A secure window, as Chrome's incognito tabs: Recents opens on the live
    // task, which the screenshot switch alone does not hide.
    DisposableEffect(activity, hidesFromRecents) {
        val window = activity?.window
        if (hidesFromRecents) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (hidesFromRecents) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

/**
 * The system prompt for the page in front. Another page that came to the
 * front while it was up does not leave this one open behind it.
 */
private suspend fun unlockFront(activity: FragmentActivity, pages: BrowserPages, session: PageSession): Boolean {
    if (!PrivateTabLock.unlock(activity, session.privateLockId)) return false
    if (pages.active !== session) {
        PrivateTabLock.lock()
        return false
    }
    return true
}

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

/** The page menu's group entry for [tab]. A notice says where the tab went: the page shows nothing of its group. */
private fun menuTabGroup(
    tab: OpenTab,
    pages: BrowserPages,
    viewModel: MiniBrowserViewModel,
    context: Context,
) = MenuTabGroup(
    inGroup = tab.groupId != null,
    groups = pages.store.cards().asReversed().mapNotNull { it.group },
    onJoin = { existing ->
        // The group can have gone while the menu was open: the tab stays.
        if (existing == null || pages.store.group(existing.id) != null) {
            val group = existing?.also { pages.store.addToGroup(tab, it.id) } ?: pages.store.makeGroup(tab)
            Haptics.perform(context, Haptics.Kind.SELECTION)
            viewModel.showActionNotice(
                message = context.getString(R.string.page_menu_tab_group_added, group.name),
                onAction = {
                    pages.store.tabContaining(tab.primary.id)
                        ?.takeIf { it.groupId == group.id }
                        ?.let(pages.store::removeFromGroup)
                },
                actionLabel = context.getString(R.string.common_undo),
            )
        }
    },
    onLeave = {
        Haptics.perform(context, Haptics.Kind.SELECTION)
        pages.store.removeFromGroup(tab)
    },
)
