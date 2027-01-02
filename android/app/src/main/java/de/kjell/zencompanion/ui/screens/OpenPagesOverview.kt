package de.kjell.zencompanion.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.RoundedCorner
import de.kjell.zencompanion.ui.browser.BrowserCommand
import de.kjell.zencompanion.ui.browser.movedMark
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.BookmarksSaving
import de.kjell.zencompanion.data.KeptPageLifetime
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.data.SaveKind
import de.kjell.zencompanion.data.TabLayout
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.LocalDesktopBrowser
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.PageSession
import de.kjell.zencompanion.ui.browser.PrivateTabLock
import de.kjell.zencompanion.ui.components.Favicon
import de.kjell.zencompanion.ui.components.PinDestination
import de.kjell.zencompanion.ui.components.PinDestinationModel
import de.kjell.zencompanion.ui.components.ZenIconView
import de.kjell.zencompanion.ui.motion.DragValue
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.motion.springStiffness
import de.kjell.zencompanion.ui.sendtab.SendToDeviceMenu
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.NebelwaldBackground
import de.kjell.zencompanion.ui.theme.ZenMenuCheck
import de.kjell.zencompanion.ui.theme.ZenSelectableMenuItem
import de.kjell.zencompanion.ui.theme.rememberGroupFog
import de.kjell.zencompanion.ui.theme.PrivateInk
import de.kjell.zencompanion.ui.theme.PrivatePageDark
import de.kjell.zencompanion.ui.theme.MenuTouch
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenMenuGroup
import de.kjell.zencompanion.ui.theme.ZenMenuGroupGap
import de.kjell.zencompanion.ui.theme.ZenMenuItem
import de.kjell.zencompanion.ui.theme.ZenMenuTiles
import de.kjell.zencompanion.ui.theme.ZenTile
import de.kjell.zencompanion.ui.theme.notesMenuTouch
import de.kjell.zencompanion.ui.theme.rememberTouchMenuPositionProvider
import de.kjell.zencompanion.ui.theme.zenMenuItemColors
import de.kjell.zencompanion.util.Haptics
import de.kjell.zencompanion.util.PageTitle
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Cards this far from the deck's focus hold their picture; the others let go
 * of it once the disk can give it back. A card ahead is off screen past about
 * 1.4 cards ([PageDeckGeometry.frame]); cards behind tuck in with a sliver of
 * at least a few pixels up to about 5 cards back. One card of margin on top.
 */
private const val PICTURE_CARDS_AHEAD = 3f
private const val PICTURE_CARDS_BEHIND = 6f

/** A tapped card growing back into its page, and the deck parting around it. */
internal val DeckOpenSpring = spring<Float>(stiffness = 440f, visibilityThreshold = 0.002f)

/** A group's hand opening into its deck, and closing again. As iOS `TabGroupFlight`. */
internal val GroupOpenSpring =
    spring<Float>(dampingRatio = 0.92f, stiffness = springStiffness(0.42), visibilityThreshold = 0.001f)
internal val GroupCloseSpring = spring<Float>(stiffness = springStiffness(0.36), visibilityThreshold = 0.001f)

/**
 * Where the iPhone's app switcher puts its cards, as one pure calculation, so
 * the page can land exactly on its card without measuring anything (port of
 * iOS `PageDeckGeometry`). A card is the page alone: below the status bar and
 * down to where the bar starts. The
 * focused card sits right of the middle; each card further right lies on top
 * and runs away quickly, each further left tucks in behind.
 */
internal class PageDeckGeometry(
    val screen: Size,
    val count: Int,
    /** The strip under the page, behind the bar: no part of a card. */
    private val bottomBand: Float,
    /** The status bar's strip above the page: no part of a card either. */
    private val topBand: Float = 0f,
    /** Pixels per dp, for the room kept clear around the focused card. */
    density: Float = 1f,
) {
    private val pageHeight = max(0f, screen.height - bottomBand - topBand)
    private val headerReserve = HeaderReserveDp * density
    private val dockReserve = DockReserveDp * density

    /**
     * The largest scale at which the card still fits between its name and the
     * overview's buttons. Only a short screen needs it: a phone held sideways,
     * where the usual scale ran the card under the buttons.
     */
    private val fitScale =
        if (pageHeight > 0f) max(0.3f, (screen.height - headerReserve - dockReserve) / pageHeight) else FocusScale
    private val focusScale = min(FocusScale, fitScale)

    /**
     * The usual place while the card clears its name and the buttons there,
     * otherwise the middle of the room between them. A short window can need
     * the move before the card has to shrink.
     */
    private val middleY: Float = run {
        val usual = screen.height * Middle
        val half = pageHeight * focusScale / 2f
        val clears = usual - half >= headerReserve && usual + half <= screen.height - dockReserve
        if (clears) usual else (headerReserve + screen.height - dockReserve) / 2f
    }

    val cardSize = Size(screen.width * focusScale, pageHeight * focusScale)

    /**
     * How far a card is lifted before it leaves without a flick: iOS takes
     * 22 % of a card's height (`OpenPagesOverview.swift`, `releaseLift`). Its
     * card runs from under the status bar to the screen's bottom edge, while
     * this deck's stops above the bar; 22 % of that shorter card is a shorter
     * lift, and a slow drag iOS drops back would close a tab here. So the
     * distance is the one iOS would ask for on this screen.
     */
    val throwDistance: Float = max(0f, screen.height - topBand) * focusScale * LiftThrowShare

    /** Where a page sits at full size. */
    val pageFrame = Rect(0f, topBand, screen.width, topBand + pageHeight)

    /** [cards] is fractional while one leaves, so the deck's end moves with it. */
    fun frame(index: Float, focus: Float, cards: Float = count.toFloat()): Rect {
        val offset = index - focus
        val scale = focusScale + ScaleStep * offset.coerceIn(-4f, 2f)
        val width = screen.width * scale
        val height = pageHeight * scale
        val left = screen.width * left(min(3f, offset)) + endShift(focus, cards)
        val top = middleY - height / 2
        return Rect(left, top, left + width, top + height)
    }

    /** With nothing on top of it the last card moves to the true middle. */
    private fun endShift(focus: Float, cards: Float): Float {
        val last = max(0f, cards - 1f)
        val near = (1f - (last - focus)).coerceIn(0f, 1f)
        val eased = near * near * (3f - 2f * near)
        val centered = (screen.width - cardSize.width) / 2f
        return (centered - screen.width * RestingLeft) * eased
    }

    private fun left(offset: Float): Float = if (offset < 0f) {
        RestingLeft + BehindSpread * (BehindGrowth.pow(offset) - 1f)
    } else {
        RestingLeft + AheadSpread * (AheadGrowth.pow(offset) - 1f)
    }

    companion object {
        const val FocusScale = 0.6875f
        private const val ScaleStep = 0.0105f
        private const val RestingLeft = 0.29f
        private const val BehindSpread = 0.369f
        private const val BehindGrowth = 2.39f
        private const val AheadSpread = 0.3876f
        private const val AheadGrowth = 2.29f
        /** A little below the screen's middle: a card is the page alone, shorter than the screen. */
        private const val Middle = 0.52f
        /** Kept clear above the focused card for its icon and name. */
        private const val HeaderReserveDp = 44f
        /** Kept clear below it for the overview's buttons. */
        private const val DockReserveDp = 100f
        /** The share of a card's height iOS makes a lift leave without a flick. */
        private const val LiftThrowShare = 0.22f
    }
}

/** How round this display's corners are, where the system says. */
@Composable
internal fun rememberDisplayCornerPx(): Float {
    val view = LocalView.current
    return remember(view) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius?.toFloat() ?: 0f
        } else {
            0f
        }
    }
}

/**
 * Gentler than the display's own curve scaled down with the card: a page's
 * header sits right in the top corners and would be cut off.
 */
@Composable
internal fun rememberDeckCardCornerPx(): Float {
    val display = rememberDisplayCornerPx()
    val least = with(LocalDensity.current) { 14.dp.toPx() }
    return max(least, display * PageDeckGeometry.FocusScale * CardCornerShare)
}

private const val CardCornerShare = 0.8f

/** A grid card's shape: the top of a page. */
internal const val GridCardAspect = PageGridGeometry.Aspect

/** Whether a card is the one the overview was told to hide, expand or exclude. */
internal fun cardMatchesId(tab: OpenTab, id: String?): Boolean =
    id != null && (tab.id == id || (tab.group == null && tab.contains(id)))

/** The tabs the overview shows: every open tab except the excluded one. */
internal fun overviewVisibleTabs(tabs: List<OpenTab>, excludedCardId: String?): List<OpenTab> =
    tabs.filterNot { cardMatchesId(it, excludedCardId) }

internal fun pageCardTitle(page: OpenPage, privateTitle: String, newPageTitle: String): String = when {
    // A private page keeps its site to itself: one name for all of them.
    page.isPrivate -> privateTitle
    page.url.isEmpty() -> newPageTitle
    else -> PageTitle.headline(page.title, page.url)
}

/**
 * A card's name: both halves of a split joined, private halves kept anonymous.
 * A group's is its own.
 */
internal fun tabCardTitle(tab: OpenTab, privateTitle: String, newPageTitle: String): String {
    tab.group?.let { return it.name }
    if (tab.pages.all { it.isPrivate }) return privateTitle
    if (tab.isSplit) {
        return tab.pages.joinToString(" · ") { page ->
            if (page.isPrivate) privateTitle else pageCardTitle(page, privateTitle, newPageTitle)
        }
    }
    return pageCardTitle(tab.primary, privateTitle, newPageTitle)
}

/**
 * The page a card's menu can share, save, bookmark or send. Those act on one
 * page, and a split is two: null, and its menu goes without them.
 */
internal fun tabMenuPage(tab: OpenTab): OpenPage? = tab.primary.takeUnless { tab.isSplit }

/**
 * A split's grid cell aspect: at least the usual card's, wider when the split
 * is side by side so neither half is cropped away.
 */
internal fun splitGridAspect(layout: SplitCardLayout, base: Float = GridCardAspect): Float {
    if (layout.screen.width <= 0f || layout.screen.height <= 0f) return base
    val page = layout.page
    if (page.height <= 0f || page.width <= 0f) return base
    return max(base, page.width / page.height)
}

internal fun tabGridAspect(tab: OpenTab, layout: SplitCardLayout, base: Float = GridCardAspect): Float =
    if (tab.face.isSplit) splitGridAspect(layout, base) else base

/**
 * Both pages of a split as one card, on black: in the deck, in the grid, on
 * the way back to the screen, and beside another tab while the bar is swiped.
 * [corner] and the layout are in dp. [expansion] 1 is the card grown back to
 * the whole screen, reaching past its own bounds into the safe-area strips.
 * Port of iOS `SplitCardContent`.
 */
@Composable
internal fun SplitCardContent(
    tab: OpenTab,
    pages: BrowserPages,
    split: OpenSplit,
    layout: SplitCardLayout,
    corner: Float,
    expansion: Float = 0f,
    /** False where the caller loads and drops the pictures itself, as the deck does. */
    loadsPictures: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val screenRadius = rememberDisplayCornerPx() / density.density
    val surface = MaterialTheme.colorScheme.surface
    LaunchedEffect(tab.pages.map { it.id }, loadsPictures) {
        if (!loadsPictures) return@LaunchedEffect
        for (page in tab.pages) pages.session(page.id)?.let(pages::loadShot)
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val cardSize = Size(
            constraints.maxWidth.toFloat() / density.density,
            constraints.maxHeight.toFloat() / density.density,
        )
        if (cardSize.width > 0f && cardSize.height > 0f) {
            val geo = layout.cardGeometry(
                cardSize = cardSize,
                ratio = split.ratio,
                corner = corner,
                screenRadius = screenRadius,
                expansion = expansion,
            )
            Box(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .offset(x = geo.whole.left.dp, y = geo.whole.top.dp)
                        .size(
                            geo.whole.width.coerceAtLeast(0f).dp,
                            geo.whole.height.coerceAtLeast(0f).dp,
                        )
                        .background(Color.Black, RoundedCornerShape(geo.outer.coerceAtLeast(0f).dp)),
                )
                if (tab.pages.size >= 2) {
                    SplitCardPane(tab.pages[0], geo.first, pages, surface)
                    SplitCardPane(tab.pages[1], geo.second, pages, surface)
                }
                Box(
                    Modifier
                        .offset(
                            x = (geo.handleCenter.x - geo.handleWidth / 2f).dp,
                            y = (geo.handleCenter.y - geo.handleHeight / 2f).dp,
                        )
                        .size(
                            geo.handleWidth.coerceAtLeast(0f).dp,
                            geo.handleHeight.coerceAtLeast(0f).dp,
                        )
                        .background(
                            color = Color.White.copy(alpha = geo.handleOpacity.coerceIn(0f, 1f)),
                            shape = RoundedCornerShape(percent = 50),
                        ),
                )
            }
        }
    }
}

/** One page of [SplitCardContent], in its pane's window and corners (dp). */
@Composable
private fun SplitCardPane(
    page: OpenPage,
    half: SplitCardHalf,
    pages: BrowserPages,
    surface: Color,
) {
    val session = remember(page.id) { pages.session(page.id) }
    val state = session?.viewModel?.state?.collectAsState()?.value
    val color = state?.siteThemeColor.takeIf { state?.pageError == null } ?: surface
    Box(
        Modifier
            .offset(x = half.frame.left.dp, y = half.frame.top.dp)
            .size(
                half.frame.width.coerceAtLeast(0f).dp,
                half.frame.height.coerceAtLeast(0f).dp,
            )
            .clip(SplitPaneShape(half.radii))
            .background(color),
    ) {
        if (page.isPrivate) {
            PrivatePageCover()
        } else {
            OpenPageShot(
                page = page,
                session = session,
                surface = surface,
                contentScale = SplitShotScale,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = half.leading.coerceAtLeast(0f).dp,
                        top = half.top.coerceAtLeast(0f).dp,
                        end = half.trailing.coerceAtLeast(0f).dp,
                    ),
            )
        }
    }
}

/**
 * A half's picture is as wide as its pane and stops above the pane's bar, so
 * it keeps its size and the page's colour goes on below it, as on screen. Only
 * a picture taken in another shape (the phone turned since) fills the pane.
 */
private val SplitShotScale = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val wide = dstSize.width / max(srcSize.width, 1f)
        val left = dstSize.height - srcSize.height * wide
        return if (left <= dstSize.height * 0.4f) {
            ScaleFactor(wide, wide)
        } else {
            ContentScale.Crop.computeScaleFactor(srcSize, dstSize)
        }
    }
}

/** How much smaller the cards get as they step back for a new page. */
private const val RecedeShrink = 0.1f

private enum class DeckDrag { SIDEWAYS, UP, IGNORED }

private enum class DeckTouch { TAP, DRAG, LIFTED }

/**
 * Every open tab as a card, a normal page or a split's two pages: the app
 * switcher's deck or a grid, and the pinch that turns one into the other.
 * While the fingers move, the cards only grow or shrink with them; past a
 * point they snap over, each card flying from its place in the one layout to
 * its place in the other (see [TabLayoutPinch]).
 */
@Composable
internal fun OpenPagesOverview(
    pages: BrowserPages,
    openPages: List<OpenPage>,
    activeId: String?,
    /** Signed out a card offers no "Pin to space": there is nowhere to pin. */
    signedIn: Boolean,
    spaces: List<ZenSpaces.ZenSpace>,
    /** Folders are offered only when the save lands as a pinned tab. */
    saveKind: SaveKind,
    /** The app switcher (default) or a two-column grid of the same pages. */
    tabLayout: TabLayout = TabLayout.APP_SWITCHER,
    /** A pinch chose the other layout: it is the setting from now on. */
    onSetTabLayout: (TabLayout) -> Unit = {},
    /** Where the grid's cells are, for the page to fly into and out of. */
    gridFrames: GridCardFrames = remember { GridCardFrames() },
    /** The card the page itself stands in for right now. */
    hiddenCardId: String?,
    /** The card growing back into its page, and how far it has got. */
    expandingCardId: String?,
    expansion: () -> Float,
    /** A page that is not part of the deck yet. */
    excludedCardId: String?,
    /** 0 with only the page on screen, 1 with the deck fully there. */
    reveal: () -> Float,
    /**
     * Cards that lie on top of the page's own card wait until it has landed:
     * the page flies above the deck and could not pass under them.
     */
    aheadReveal: () -> Float,
    /** Status bar height: the page, and so each card, starts below it. */
    topInsetPx: Float,
    /** The strip under the page, behind the bar: no part of a card. */
    bottomBandPx: Float,
    onOpen: (OpenPage) -> Unit,
    onPin: (OpenTab, PinDestination) -> Unit,
    onShare: (OpenPage) -> Unit,
    /** Opens the bookmark sheet for a card's page. */
    onBookmark: (OpenPage) -> Unit,
    /** Opens the device list for a card's page. */
    onSendToDevice: (OpenPage) -> Unit,
    /**
     * Where a split's card cuts its pages, in dp. Null keeps the screen's
     * bounds below the status bar and no side strips, for callers that never
     * show a split.
     */
    splitLayout: SplitCardLayout? = null,
    /**
     * A card was chosen, with its tab. When null, [onOpen] gets the tab's
     * representative page: the half of a split used last.
     */
    onOpenTab: ((OpenTab) -> Unit)? = null,
    /**
     * How far the cards have stepped back for a new page: 0 at rest, 1 once
     * they are gone. Only the cards; the fog they lie on stays as it is.
     */
    recede: () -> Float = { 0f },
    /** The group whose tabs are shown; null at the top level. */
    groupId: String? = null,
    onSetGroupId: (String?) -> Unit = {},
    /** A card's menu came up or went: the screen behind it is dimmed meanwhile. */
    onMenuShown: (Boolean) -> Unit = {},
    /** Takes the cards' keys: the arrows, Enter, Escape and closing a card. */
    shortcuts: ShortcutTargets? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val zen = LocalZenColors.current
    val drawer = LocalSpacesDrawer.current
    val reduceMotion = rememberReducedMotion()
    // Tabs, not pages: a split is one card, and so is a group. Changes to
    // either also change which pages share a card, so all are followed.
    val splitsNow by pages.store.splits.collectAsState()
    val groupsNow by pages.store.groups.collectAsState()
    val sortOrder by pages.store.sortOrder.collectAsState()
    // What the overview itself does to the groups shows in the same frame,
    // together with the order and focus it sets for it.
    var levelChanges by remember { mutableIntStateOf(0) }
    // A group that lost its last tab is none any more.
    val level = remember(groupId, groupsNow, levelChanges) { groupId?.let(pages.store::group) }
    val allCards = remember(openPages, splitsNow, groupsNow, levelChanges, level?.id, sortOrder) {
        pages.store.cards(level?.id)
    }
    val open = remember(allCards, excludedCardId) { overviewVisibleTabs(allCards, excludedCardId) }
    val activeTabId = remember(activeId, allCards) {
        activeId?.let { id -> allCards.firstOrNull { it.contains(id) }?.id }
    }
    // Fixed when the deck comes up: like the running apps, the deck reorders
    // only the next time it opens, never under the finger or a tapped card.
    // Another sort order from Settings, which opens over it, applies at once.
    fun orderOf(cards: List<OpenTab>): List<String> = overviewVisibleTabs(cards, excludedCardId).map { it.id }
    var order by remember(sortOrder) { mutableStateOf(orderOf(pages.store.cards(level?.id))) }
    // The deck's own numbers, written by the finger in the event that moved
    // it: a card is where the finger is on the next frame, exactly as iOS
    // assigns its @State in the drag.
    val focus = remember {
        DragValue(
            (order.indexOf(activeTabId).takeIf { it >= 0 } ?: (order.size - 1).coerceAtLeast(0)).toFloat(),
        )
    }
    // Sorted anew, the deck rests on the tab on screen, or on the newest.
    val sortedBy = remember { arrayOf(sortOrder) }
    LaunchedEffect(sortOrder) {
        if (sortedBy[0] == sortOrder) return@LaunchedEffect
        sortedBy[0] = sortOrder
        focus.snap((order.indexOf(activeTabId).takeIf { it >= 0 } ?: (order.size - 1).coerceAtLeast(0)).toFloat())
    }
    fun chooseTab(tab: OpenTab) {
        if (onOpenTab != null) onOpenTab(tab) else onOpen(pages.store.representative(tab))
    }
    // A popup can arrive while the deck is up; it is the newest.
    val ordered = order.mapNotNull { id -> open.firstOrNull { it.id == id } } + open.filter { it.id !in order }

    /** A group opening or closing, and how far it is open. */
    var flight by remember { mutableStateOf<TabGroupFlight?>(null) }
    val flightProgress = remember { DragValue(0f) }
    /** The cards coming in on another level where they do not fly. */
    val levelFade = remember { DragValue(1f) }
    /** The group the reader just came out of: the grid comes back on its card. */
    var leftGroupId by remember { mutableStateOf<String?>(null) }
    /** Where the top level's grid was when a group was opened from it. */
    var outerGridStart by remember { mutableStateOf<GridStart?>(null) }
    var renamedGroup by remember { mutableStateOf<OpenTabGroup?>(null) }
    /** The group "Add tabs" picks tabs for. */
    var fillingGroupId by rememberSaveable { mutableStateOf<String?>(null) }

    // Ahead of the setting by the moment it takes to come back around.
    // One state for good, never keyed on the setting: the pinch's long-lived
    // loop holds on to it.
    var layout by remember { mutableStateOf(tabLayout) }
    LaunchedEffect(tabLayout) { layout = tabLayout }
    /** The fingers have the cards; letting go now takes them back. */
    var tracking by remember { mutableStateOf(false) }
    var morph by remember { mutableStateOf<TabLayoutMorph?>(null) }
    val morphProgress = remember { DragValue(0f) }
    val zoom = remember { DragValue(1f) }
    /** The point that stays put while the cards grow or shrink. */
    var zoomOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    var snapJob by remember { mutableStateOf<Job?>(null) }
    val zoomed = Modifier
        .graphicsLayer {
            transformOrigin = zoomOrigin
            scaleX = zoom.value
            scaleY = zoom.value
        }
        // A new page takes over: the cards step back as they go, the way a
        // page does behind the address sheet. Read in the draw phase.
        .graphicsLayer {
            val scale = 1f - RecedeShrink * recede()
            transformOrigin = TransformOrigin(0.5f, 0f)
            scaleX = scale
            scaleY = scale
            alpha = levelFade.value.coerceIn(0f, 1f)
        }

    fun finishMorph() {
        morph = null
        zoom.snap(1f)
    }
    // A card grows into its page: whatever layout was still on its way is
    // there at once, so the card starts from its place.
    LaunchedEffect(expandingCardId) {
        if (expandingCardId != null) {
            snapJob?.cancel()
            finishMorph()
            flight = null
        }
    }

    // MARK: Groups

    fun splitLayoutFor(screen: Size) = splitLayout ?: SplitCardLayout(
        screen = Size(screen.width / density.density, screen.height / density.density),
        top = topInsetPx / density.density,
        leading = 0f,
        trailing = 0f,
    )

    /** Every card's whole place in the grid that is laid out now, [measured] on screen. */
    fun gridSlots(cards: List<OpenTab>, screen: Size, measured: (Rect) -> Rect = { it }): List<Rect> {
        val known = buildMap {
            cards.forEachIndexed { index, tab -> gridFrames.place(tab.id)?.let { put(index, measured(it)) } }
        }
        val layoutForCards = splitLayoutFor(screen)
        return PageGridGeometry(
            width = screen.width,
            density = density.density,
            top = topInsetPx + with(density) { GridTopPadding.toPx() },
        ).slots(cards.size, known, cards.map { tabGridAspect(it, layoutForCards) })
    }

    /** The cards' places as they leave for another level; null where they do not fly from a grid. */
    fun gridSlotsNow(): List<Rect>? {
        if (layout != TabLayout.GRID) return null
        val screen = gridFrames.grid?.takeIf { it.isAttached }?.size ?: return null
        return gridSlots(ordered, Size(screen.width.toFloat(), screen.height.toFloat()))
    }

    /**
     * After the way back both levels' cards have their pictures. Only those of
     * the cells that are there keep them, once no other flight needs them.
     */
    suspend fun dropGridShots() {
        delay(400)
        if (flight != null || morph != null || layout != TabLayout.GRID) return
        val cards = pages.store.cards()
        val shown = (cards + cards.flatMap { it.members })
            .filter { gridFrames.places.containsKey(it.id) }
            .flatMap { it.shownPages }.map { it.id }.toSet()
        for (page in cards.flatMap { it.pages }) if (page.id !in shown) pages.dropShot(page.id)
    }

    fun changeLevel(id: String?, cards: List<OpenTab>, rest: Int, way: TabGroupFlight, from: Float = 1f) {
        val opens = id != null
        leftGroupId = if (opens) null else way.groupId
        focus.snap(rest.toFloat())
        order = cards.map { it.id }
        levelChanges++
        onSetGroupId(id)
        if ((layout != TabLayout.APP_SWITCHER && way.grid == null) || reduceMotion) {
            flight = null
            levelFade.snap(0f)
            scope.launch { levelFade.animateTo(1f, tween(220)) }
            return
        }
        flight = way
        flightProgress.snap(if (opens) 0f else from)
        scope.launch {
            // The cards are on screen where they were first, and go from there.
            withFrameNanos { }
            way.grid?.let { grid ->
                // The new grid lies under them, unseen: its cells say where to.
                var frames = 0
                while (flight === way && cards.none { gridFrames.place(it.id) != null } && frames++ < 10) withFrameNanos { }
                if (flight !== way) return@launch
                val screen = gridFrames.grid?.size
                val slots = screen?.let { gridSlots(cards, Size(it.width.toFloat(), it.height.toFloat())) }
                if (opens) grid.inner = slots else grid.outer = slots
                // Both grids' cards come up in these frames. Started among
                // them, a slow phone would be through before it shows any of it.
                var last = withFrameNanos { it }
                for (frame in 0 until 8) {
                    val now = withFrameNanos { it }
                    if (now - last < 40_000_000L) break
                    last = now
                }
                if (flight !== way) return@launch
            }
            flightProgress.animateTo(if (opens) 1f else 0f, if (opens) GroupOpenSpring else GroupCloseSpring)
            // Not a later flight's: that one ends somewhere else.
            if (flight === way) {
                flight = null
                // Inside a group the cards outside keep theirs for the way back.
                if (way.grid != null && !opens) dropGridShots()
            }
        }
    }

    /** The group's tabs leave its card and take their places as a deck of their own. */
    fun openGroup(card: OpenTab) {
        val group = card.group ?: return
        if (flight != null || morph != null || tracking) return
        val inner = overviewVisibleTabs(pages.store.cards(group.id), excludedCardId)
        val rest = inner.indexOfFirst { it.contains(activeId) }.takeIf { it >= 0 } ?: (inner.size - 1).coerceAtLeast(0)
        val slots = gridSlotsNow()
        outerGridStart = gridFrames.state?.takeIf { slots != null }?.let {
            GridStart(it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset, it.layoutInfo.visibleItemsInfo.size)
        }
        changeLevel(
            group.id, inner, rest,
            TabGroupFlight(
                group.id, ordered, focus.value, inner, rest.toFloat(),
                grid = slots?.let { TabGroupFlight.Grid(outer = it, inner = null) },
            ),
        )
    }

    /** Back to the deck the group is a card in, on that card. */
    fun closeGroup() {
        val group = level ?: return
        if (morph != null || tracking) return
        // Still on the way in: the same cards turn round where they are.
        flight?.takeIf { it.groupId == group.id }?.let { turning ->
            changeLevel(
                null, turning.outer, turning.outerFocus.roundToInt(),
                TabGroupFlight(
                    group.id, turning.outer, turning.outerFocus, turning.inner, turning.innerFocus,
                    grid = turning.grid?.let { TabGroupFlight.Grid(outer = it.outer, inner = it.inner) },
                ),
                from = flightProgress.value,
            )
            return
        }
        val outer = overviewVisibleTabs(pages.store.cards(), excludedCardId)
        val rest = outer.indexOfFirst { it.id == group.id }.takeIf { it >= 0 } ?: (outer.size - 1).coerceAtLeast(0)
        changeLevel(
            null, outer, rest,
            TabGroupFlight(
                group.id, outer, rest.toFloat(), ordered, focus.value,
                grid = gridSlotsNow()?.let { TabGroupFlight.Grid(outer = null, inner = it) },
            ),
        )
    }

    fun showTopLevel() {
        val outer = overviewVisibleTabs(pages.store.cards(), excludedCardId)
        order = outer.map { it.id }
        focus.snap((outer.size - 1).coerceAtLeast(0).toFloat())
        levelChanges++
        onSetGroupId(null)
    }

    /** A group's last tab takes the group with it: back to the deck outside. */
    fun leaveEmptiedGroup() {
        levelChanges++
        if (groupId != null && pages.store.group(groupId) == null) showTopLevel()
    }
    // Closed from elsewhere, by its lifetime or another screen.
    LaunchedEffect(groupId, level == null) {
        if (groupId != null && level == null) showTopLevel()
    }

    val groupActions = TabGroupActions(
        fog = rememberGroupFog(level?.palette?.fog),
        onColor = pages.store::setGroupColor,
        groups = ordered.asReversed().filter { it.group != null },
        // The card stays where it is and is a group's from now on.
        onNew = { tab ->
            val group = pages.store.makeGroup(tab)
            order = ordered.map { if (it.id == tab.id) group.id else it.id }
            levelChanges++
        },
        onAdd = { tab, card ->
            pages.store.addToGroup(tab, card.id)
            leaveEmptiedGroup()
        },
        onRemove = { tab ->
            pages.store.removeFromGroup(tab)
            leaveEmptiedGroup()
        },
        onAddTabs = { card -> fillingGroupId = card.id },
        onRename = { card -> renamedGroup = card.group },
        pinSpaces = if (signedIn) spaces else emptyList(),
        pinsGroups = saveKind == SaveKind.PINNED || LocalDesktopBrowser.current?.savesNormalGroups != true,
        onPin = onPin,
        // The group's tabs take its card's place in the deck.
        onUngroup = { card ->
            val index = ordered.indexOfFirst { it.id == card.id }
            order = ordered.flatMap { if (it.id == card.id) card.members.map { tab -> tab.id } else listOf(it.id) }
            pages.store.ungroup(card.id)
            levelChanges++
            if (index >= 0) focus.snap((index + card.members.size - 1).toFloat())
        },
    )
    /**
     * The tabs picked in "Add tabs". Inside the group the deck comes to rest
     * on the newest of them, outside on the group's card.
     */
    fun addTabs(tabs: List<OpenTab>, group: OpenTabGroup) {
        if (tabs.isEmpty() || pages.store.group(group.id) == null) return
        Haptics.perform(context, Haptics.Kind.SELECTION)
        val added = tabs.map { it.id }.toSet()
        pages.store.addToGroup(tabs, group.id)
        val rest = if (level == null) {
            order = ordered.map { it.id }.filter { it !in added }
            order.indexOf(group.id)
        } else {
            order = orderOf(pages.store.cards(level.id))
            order.indexOfLast { it in added }
        }
        levelChanges++
        focus.snap((if (rest >= 0) rest else (order.size - 1).coerceAtLeast(0)).toFloat())
    }

    /** What the group's own menu does from inside it: ending it leads out. */
    val insideActions = TabGroupActions(
        groups = emptyList(),
        onNew = {},
        onAdd = { _, _ -> },
        onRemove = {},
        onAddTabs = groupActions.onAddTabs,
        onRename = groupActions.onRename,
        pinSpaces = groupActions.pinSpaces,
        pinsGroups = groupActions.pinsGroups,
        onPin = groupActions.onPin,
        onColor = groupActions.onColor,
        // The deck stays on the tab that was in front.
        onUngroup = { card ->
            val front = ordered.getOrNull(kotlin.math.round(focus.value).toInt())?.id
            flight = null
            pages.store.ungroup(card.id)
            leftGroupId = front
            showTopLevel()
            order.indexOf(front).takeIf { it >= 0 }?.let { focus.snap(it.toFloat()) }
        },
    )
    // The spaces close first; then back leads out of the group.
    BackHandler(enabled = level != null && expandingCardId == null && drawer?.isOpen != true) { closeGroup() }

    /** The card the keyboard marks. None until an arrow is pressed. */
    val cardKeys = remember { CardKeys() }
    val hostView = LocalView.current
    SideEffect {
        shortcuts?.cards = cards@{ command, press ->
            if (command == BrowserCommand.ESCAPE) {
                if (level == null || expandingCardId != null) return@cards false
                closeGroup()
                return@cards true
            }
            val marked = ordered.indexOfFirst { it.id == cardKeys.marked }.takeIf { it >= 0 }
            // Without a mark Enter is for the button the keyboard is on, but
            // never for the page, which keeps the focus out of sight.
            if (command == BrowserCommand.OPEN_CARD && marked == null) return@cards !hostView.isFocused
            if (command != BrowserCommand.CLOSE_TAB && !command.isCardKey) return@cards keepsFromPage(command, press)
            // As for a finger: only cards at rest.
            val atRest = reveal() >= 0.99f && expandingCardId == null && hiddenCardId == null &&
                flight == null && morph == null && !tracking
            if (!atRest) return@cards true
            when (command) {
                BrowserCommand.OPEN_CARD -> marked?.let {
                    cardKeys.marked = null
                    cardKeys.open(ordered[it])
                }
                BrowserCommand.CLOSE_TAB -> marked?.let {
                    // The one that moves up into its place, at the end the one before.
                    val beside = ordered.getOrNull(it + 1) ?: ordered.getOrNull(it - 1)
                    if (cardKeys.close(ordered[it])) cardKeys.marked = beside?.id
                }
                else -> movedMark(
                    command = command,
                    marked = marked,
                    start = ordered.indexOfFirst { it.contains(activeId) }.takeIf { it >= 0 } ?: ordered.lastIndex,
                    count = ordered.size,
                    columns = GridColumns.takeIf { layout == TabLayout.GRID },
                )?.let {
                    cardKeys.marked = ordered[it].id
                    cardKeys.show(it)
                }
            }
            true
        }
    }
    renamedGroup?.let { group ->
        RenameGroupDialog(
            group = group,
            onRename = { pages.store.renameGroup(group.id, it) },
            onDismiss = { renamedGroup = null },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val motion = remember { spring<Float>(stiffness = springStiffness(0.42), visibilityThreshold = 0.0005f) }
        val layoutForCards = remember(screen, topInsetPx, density.density, splitLayout) { splitLayoutFor(screen) }

        /**
         * The other layout takes over, fingers still down or just up. Every
         * card goes from its place in the one to its place in the other while
         * the zoom comes back to rest.
         */
        fun snapLayout(start: Offset) {
            val target = if (layout == TabLayout.GRID) TabLayout.APP_SWITCHER else TabLayout.GRID
            Haptics.perform(context, Haptics.Kind.IMPACT)
            // Measured as they are drawn; taken back to where they rest.
            val still = Offset(zoomOrigin.pivotFractionX * screen.width, zoomOrigin.pivotFractionY * screen.height)
            fun rested(point: Offset) = still + (point - still) / zoom.value
            val slots = gridSlots(ordered, screen) { Rect(rested(it.topLeft), rested(it.bottomRight)) }
            // The deck comes up on the card between the fingers.
            val picked = if (target == TabLayout.APP_SWITCHER) PageGridGeometry.nearest(start, slots) else null
            val rest = picked?.toFloat() ?: kotlin.math.round(focus.value)
            focus.snap(rest)
            tracking = false
            layout = target
            onSetTabLayout(target)
            if (reduceMotion) {
                finishMorph()
                return
            }
            val toGrid = target == TabLayout.GRID
            morphProgress.snap(if (toGrid) 0f else 1f)
            morph = TabLayoutMorph(rest, ordered.mapIndexed { index, tab -> tab.id to slots[index] }.toMap())
            snapJob = scope.launch {
                // The cards are on screen where they were first, and go from there.
                withFrameNanos { }
                launch { zoom.animateTo(1f, motion) }
                launch { morphProgress.animateTo(if (toGrid) 1f else 0f, motion) }
            }.also { job ->
                job.invokeOnCompletion { cause -> if (cause == null) finishMorph() }
            }
        }

        val canPinch by rememberUpdatedState {
            morph == null && flight == null && snapJob?.isActive != true && reveal() >= 0.99f && expandingCardId == null &&
                hiddenCardId == null && ordered.isNotEmpty() &&
                (drawer == null || (!drawer.isTracking && !drawer.isOpen && drawer.progress == 0f))
        }
        // A lambda, not `::snapLayout`: references to a local function count as
        // equal, so the state would keep the one with the cards of another level.
        val currentSnap by rememberUpdatedState<(Offset) -> Unit> { snapLayout(it) }
        val currentOrdered by rememberUpdatedState(ordered)
        val currentReveal by rememberUpdatedState(reveal)

        Box(
            Modifier
                .fillMaxSize()
                .touchClearsMark(cardKeys)
                .pointerInput(screen) {
                    var start = Offset.Zero
                    detectTabLayoutPinch(
                        onStart = { point ->
                            if (!canPinch()) return@detectTabLayoutPinch false
                            start = point
                            // The deck shrinks on the spot. The grid grows out
                            // from between the fingers, so the card under them
                            // stays under them.
                            zoomOrigin = if (layout == TabLayout.APP_SWITCHER) {
                                TransformOrigin.Center
                            } else {
                                TransformOrigin(point.x / max(screen.width, 1f), point.y / max(screen.height, 1f))
                            }
                            tracking = true
                            true
                        },
                        onChange = { spread, magnification ->
                            if (tracking) {
                                if (!reduceMotion) zoom.snap(TabLayoutPinch.zoom(layout, spread))
                                if (TabLayoutPinch.snaps(layout, magnification)) currentSnap(start)
                            }
                        },
                        onEnd = { magnification, velocity ->
                            if (tracking) {
                                if (velocity != null && TabLayoutPinch.snapsOnRelease(layout, magnification, velocity)) {
                                    currentSnap(start)
                                } else {
                                    tracking = false
                                    scope.launch { zoom.animateTo(1f, motion) }
                                    // The grid that waited unseen loaded its
                                    // cells' pictures; the deck's far cards
                                    // have no use for them.
                                    if (layout == TabLayout.APP_SWITCHER) {
                                        currentOrdered.forEachIndexed { index, tab ->
                                            val away = index - focus.value
                                            if (away <= -PICTURE_CARDS_BEHIND || away >= PICTURE_CARDS_AHEAD) {
                                                for (member in tab.pages) {
                                                    pages.session(member.id)?.let(pages::dropShot)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    )
                },
        ) {
            val flying = flight.takeIf { expandingCardId == null }
            if (tracking || morph != null || flying != null) {
                NebelwaldBackground(
                    groupFog = groupActions.fog,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = reveal() },
                    dark = zen.isDark,
                )
            }
            // Under a pinch that may lead to it the grid is there already,
            // unseen: its cells say where the cards will go.
            if (layout == TabLayout.GRID || tracking) {
                val shown = layout == TabLayout.GRID && morph == null && flying == null
                // Another level is another grid, with its own place to start from.
                key(level?.id) { OpenPagesGrid(
                    pages = pages,
                    openTabs = ordered,
                    activeId = activeId,
                    startId = if (layout == TabLayout.GRID) {
                        leftGroupId?.takeIf { id -> ordered.any { it.id == id } } ?: activeTabId
                            // A group comes up on its newest tab, one of its hand's.
                            ?: ordered.lastOrNull()?.id?.takeIf { level != null }
                    } else {
                        ordered.getOrNull(focus.value.roundToInt())?.id
                    },
                    shown = shown,
                    cardLayer = zoomed,
                    startAt = outerGridStart?.takeIf { start ->
                        level == null && layout == TabLayout.GRID && start.shows(ordered.indexOfFirst { it.id == leftGroupId })
                    },
                    keepsPictures = { layout != TabLayout.GRID || flight != null },
                    hiddenCardId = hiddenCardId,
                    expandingCardId = expandingCardId,
                    expansion = expansion,
                    gridFrames = gridFrames,
                    reveal = reveal,
                    topInsetPx = topInsetPx,
                    bottomBandPx = bottomBandPx,
                    spaces = spaces,
                    canPin = signedIn && spaces.isNotEmpty(),
                    signedIn = signedIn,
                    pinsIntoFolders = saveKind == SaveKind.PINNED,
                    splitLayout = layoutForCards,
                    onOpen = { tab -> if (tab.group != null) openGroup(tab) else chooseTab(tab) },
                    onPin = onPin,
                    onShare = onShare,
                    onBookmark = onBookmark,
                    onSendToDevice = onSendToDevice,
                    onCloseTab = {
                        pages.closeTab(it.id)
                        leaveEmptiedGroup()
                    },
                    groupActions = groupActions,
                    onMenuShown = onMenuShown,
                    cardKeys = cardKeys,
                ) }
            }
            val flyingGrid = flying?.grid
            if (flying != null && flyingGrid != null) {
                TabGroupGridFlightCards(
                    flight = flying,
                    grid = flyingGrid,
                    pages = pages,
                    screen = screen,
                    splitLayout = layoutForCards,
                    activeId = activeId,
                    progress = { flightProgress.value },
                    modifier = zoomed,
                )
            } else if (flying != null) {
                TabGroupFlightCards(
                    flight = flying,
                    pages = pages,
                    screen = screen,
                    topInsetPx = topInsetPx,
                    bottomBandPx = bottomBandPx,
                    splitLayout = layoutForCards,
                    progress = { flightProgress.value },
                    modifier = zoomed,
                )
            }
            if (layout == TabLayout.APP_SWITCHER && morph == null && flying == null) {
                key(level?.id) { OpenPagesDeck(
                    pages = pages,
                    openTabs = open,
                    isEmpty = openPages.isEmpty(),
                    order = order,
                    focus = focus,
                    cardLayer = zoomed,
                    activeId = activeId,
                    signedIn = signedIn,
                    spaces = spaces,
                    saveKind = saveKind,
                    hiddenCardId = hiddenCardId,
                    expandingCardId = expandingCardId,
                    expansion = expansion,
                    reveal = reveal,
                    aheadReveal = aheadReveal,
                    topInsetPx = topInsetPx,
                    bottomBandPx = bottomBandPx,
                    splitLayout = layoutForCards,
                    onOpen = { tab -> if (tab.group != null) openGroup(tab) else chooseTab(tab) },
                    onPin = onPin,
                    onShare = onShare,
                    onBookmark = onBookmark,
                    onSendToDevice = onSendToDevice,
                    onClosed = { leaveEmptiedGroup() },
                    groupActions = groupActions,
                    onMenuShown = onMenuShown,
                    cardKeys = cardKeys,
                ) }
            }
            morph?.let { move ->
                val deck = PageDeckGeometry(screen, ordered.size, bottomBandPx, topInsetPx, density.density)
                val near = Rect(0f, -screen.height * 0.25f, screen.width, screen.height * 1.25f)
                Box(Modifier.fillMaxSize().then(zoomed).clearAndSetSemantics { }) {
                    ordered.forEachIndexed { index, tab ->
                        val slot = move.slots[tab.id] ?: return@forEachIndexed
                        val away = index - move.focus
                        if (!showsInDeck(away) && !slot.overlaps(near)) return@forEachIndexed
                        key(tab.id) {
                            MorphingPageCard(
                                tab = tab,
                                pages = pages,
                                splitLayout = layoutForCards,
                                isCurrent = tab.contains(activeId),
                                isFrontCard = index == ordered.size - 1,
                                deckFrame = deck.frame(index.toFloat(), move.focus),
                                slot = slot,
                                cardSize = deck.cardSize,
                                offset = away,
                                progress = { morphProgress.value },
                                reveal = reveal,
                                modifier = Modifier.zIndex(index.toFloat()),
                            )
                        }
                    }
                }
            }
            // Once the deck has landed, like the gear across from it.
            val settled by remember { derivedStateOf { currentReveal() >= 0.99f } }
            level?.takeIf { settled && expandingCardId == null }?.let { group ->
                TabGroupBar(
                    name = group.name,
                    onBack = { closeGroup() },
                    onMenuShown = onMenuShown,
                    menu = { dismiss ->
                        val card = remember(group) { pages.store.cards().firstOrNull { it.id == group.id } }
                        if (card != null) {
                            GroupMenuRows(card, insideActions, dismiss) {
                                dismiss()
                                Haptics.perform(context, Haptics.Kind.IMPACT)
                                flight = null
                                pages.closeTab(card.id)
                                showTopLevel()
                            }
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                        .graphicsLayer { alpha = 1f - recede() },
                )
            }
            fillingGroupId?.let { id ->
                val group = remember(id, groupsNow) { pages.store.group(id) }
                if (group == null) {
                    // It went while the sheet was up.
                    LaunchedEffect(Unit) { fillingGroupId = null }
                } else {
                    AddTabsSheet(
                        tabs = remember(openPages, splitsNow, groupsNow, sortOrder, excludedCardId) {
                            overviewVisibleTabs(pages.store.ungroupedTabs(), excludedCardId)
                        },
                        pages = pages,
                        splitLayout = layoutForCards,
                        onAdd = { addTabs(it, group) },
                        onClose = { fillingGroupId = null },
                    )
                }
            }
            // The grip on the cards' right edge: the cards and the spaces are
            // one row, and the finger goes on from the last card into them.
            if (drawer != null && expandingCardId == null) {
                OverviewDrawerGrip(
                    drawer = drawer,
                    reveal = reveal,
                    bottomBandPx = bottomBandPx,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

/**
 * The open pages the way the iPhone shows its running apps. The deck slides
 * sideways under the finger and comes to rest on a card. A card opens with a
 * tap and closes when it is pulled up; long press has the rest.
 */
@Composable
private fun OpenPagesDeck(
    pages: BrowserPages,
    openTabs: List<OpenTab>,
    /** No tab at all, the one still on its way in included. */
    isEmpty: Boolean,
    /** The cards' order, fixed while the overview is up. */
    order: List<String>,
    focus: DragValue,
    /** The pinch's zoom, on the cards alone. */
    cardLayer: Modifier,
    activeId: String?,
    signedIn: Boolean,
    spaces: List<ZenSpaces.ZenSpace>,
    saveKind: SaveKind,
    hiddenCardId: String?,
    expandingCardId: String?,
    expansion: () -> Float,
    reveal: () -> Float,
    aheadReveal: () -> Float,
    topInsetPx: Float,
    bottomBandPx: Float,
    splitLayout: SplitCardLayout,
    onOpen: (OpenTab) -> Unit,
    onPin: (OpenTab, PinDestination) -> Unit,
    onShare: (OpenPage) -> Unit,
    onBookmark: (OpenPage) -> Unit,
    onSendToDevice: (OpenPage) -> Unit,
    /** A card is closed; the level may have lost its last one. */
    onClosed: () -> Unit,
    groupActions: TabGroupActions,
    onMenuShown: (Boolean) -> Unit,
    cardKeys: CardKeys,
) {
    val zen = LocalZenColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The spaces behind the browser: the deck and they are one row.
    val drawer = LocalSpacesDrawer.current
    // Read inside the gesture's long-lived loop, so it always sees the current one.
    val currentDrawer by rememberUpdatedState(drawer)
    // The card under the deck moves while the spaces come and go; a finger on
    // the deck is read in root coordinates, where that move does not show.
    var deckCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Gone from the deck in the very frame the others have closed the gap.
    val closed = remember { mutableStateListOf<String>() }
    var liftedId by remember { mutableStateOf<String?>(null) }
    /**
     * The card a fling's spring is still settling on, while one is. A spring
     * left to run would carry the cards on inside the browser card while the
     * spaces move it aside, so the drawer ends it here ([stopDeckSettle]).
     */
    var settleTarget by remember { mutableStateOf<Float?>(null) }
    /** The card already on its way out: nothing may throw a second one after it. */
    var throwingId by remember { mutableStateOf<String?>(null) }
    /** The card on its way into a group or out of one: it fades where it is. */
    var leavingId by remember { mutableStateOf<String?>(null) }
    val lift = remember { DragValue(0f) }
    /** How far the other cards have closed the gap the lifted one will leave. */
    val gap = remember { DragValue(0f) }
    var menuCardId by remember { mutableStateOf<String?>(null) }
    val menuTouch = remember { MenuTouch() }
    ReportCardMenu(shown = openTabs.any { it.id == menuCardId }, onMenuShown)

    val open = openTabs.filter { it.id !in closed }
    // Gone for good: a card that comes back later is shown again.
    LaunchedEffect(openTabs) { closed.retainAll(openTabs.map { it.id }.toSet()) }
    val known = order.mapNotNull { id -> open.firstOrNull { it.id == id } }
    // A popup or split can arrive while the deck is up; it is the newest.
    val cards = known + open.filter { it.id !in order }
    val lifted = cards.indexOfFirst { it.id == liftedId }.takeIf { it >= 0 }

    LaunchedEffect(cards.map { it.id }) {
        val last = (cards.size - 1).coerceAtLeast(0).toFloat()
        if (focus.value > last) {
            settleTarget = null
            focus.snap(last)
        }
    }

    /** Ends a fling still on its way, on the card it was going to. */
    fun stopDeckSettle() {
        val target = settleTarget ?: return
        settleTarget = null
        focus.snap(target)
    }

    // A flick can still be settling when the spaces are grabbed: the deck ends
    // it at once, so the cards do not glide on inside the browser card while
    // the drawer slides it aside. Watched as a snapshot flow, so a swipe never
    // recomposes the deck.
    LaunchedEffect(drawer) {
        val spaces = drawer ?: return@LaunchedEffect
        snapshotFlow { spaces.isTracking || spaces.isOpen }
            .filter { it }
            .collect { stopDeckSettle() }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .semantics { isTraversalGroup = true },
    ) {
        val deck = PageDeckGeometry(
            Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
            cards.size,
            bottomBandPx,
            topInsetPx,
            LocalDensity.current.density,
        )
        val density = LocalDensity.current
        val cardWidth = with(density) { deck.cardSize.width.toDp() }
        val cardHeight = with(density) { deck.cardSize.height.toDp() }
        val current by rememberUpdatedState(cards)
        val currentLifted by rememberUpdatedState(lifted)
        val currentChooseTab by rememberUpdatedState(onOpen)
        val interactive = expandingCardId == null

        // A card changed shape (the screen turned): a page drawn at the old
        // shape would be squeezed into this one and its content would show at
        // the wrong scale. Draw the pages again at the card they now stand in;
        // this waits for their views to lay out at that size, since a picture
        // asked for sooner is the page not drawn yet, white over all of it.
        LaunchedEffect(deck.cardSize) {
            pages.refreshShots(deck.cardSize.width, deck.cardSize.height)
        }

        fun focusAfterClosing(index: Int, count: Int): Float {
            var target = kotlin.math.round(focus.value)
            if (index < target) target -= 1f
            return target.coerceIn(0f, max(0, count - 2).toFloat())
        }

        /** The card leaves over the top and the others take its place, in one move. */
        fun throwAway(tab: OpenTab, velocity: Float = 0f) {
            // One card per throw: a second finger, or a gesture that started
            // before the first card was gone, must not close another page.
            if (throwingId != null) return
            val list = current
            val index = list.indexOfFirst { it.id == tab.id }
            if (index < 0) return
            throwingId = tab.id
            liftedId = tab.id
            // The throw takes the deck's focus over; no fling is left to end.
            settleTarget = null
            scope.launch {
                // Accepted is closed: a pinch into the grid can take the deck
                // and this flight away before it lands.
                var closedPage = false
                try {
                    launch { gap.animateTo(1f, spring(stiffness = 500f, visibilityThreshold = 0.002f)) }
                    lift.animateTo(
                        -deck.screen.height,
                        spring(stiffness = 500f, visibilityThreshold = 4f),
                        initialVelocity = velocity,
                    )
                    val target = focusAfterClosing(index, list.size)
                    closed.add(tab.id)
                    liftedId = null
                    lift.snap(0f)
                    gap.snap(0f)
                    focus.snap(target)
                    closedPage = true
                    pages.closeTab(tab.id)
                    onClosed()
                } finally {
                    throwingId = null
                    if (!closedPage) {
                        pages.closeTab(tab.id)
                        onClosed()
                    }
                }
            }
        }

        /** A card's tap: the deck comes to rest on it as it grows. */
        fun openCard(tab: OpenTab, index: Int) {
            settleTarget = null
            // A group opens from where its card is.
            if (tab.group == null) scope.launch { focus.animateTo(index.toFloat(), DeckOpenSpring) }
            onOpen(tab)
        }
        SideEffect {
            cardKeys.open = { tab -> openCard(tab, cards.indexOfFirst { it.id == tab.id }) }
            cardKeys.close = { tab ->
                val free = throwingId == null
                if (free) {
                    Haptics.perform(context, Haptics.Kind.IMPACT)
                    throwAway(tab)
                }
                free
            }
            cardKeys.show = { index ->
                val target = index.toFloat()
                settleTarget = target
                scope.launch {
                    try {
                        focus.animateTo(target, spring(stiffness = 400f, visibilityThreshold = 0.002f))
                    } finally {
                        if (settleTarget == target) settleTarget = null
                    }
                }
            }
        }

        /** A card leaves this deck without closing: it fades and the others close the gap. */
        fun leaveDeck(tab: OpenTab, change: () -> Unit) {
            if (throwingId != null) return
            val list = current
            val index = list.indexOfFirst { it.id == tab.id }
            if (index < 0) return
            val from = tab.groupId
            val originalFocus = focus.value
            fun move() {
                change()
                // The group can have gone while the card faded: the tab stays.
                val page = pages.store.page(tab.face.id) ?: return
                if (page.groupId == from && closed.remove(tab.id)) {
                    focus.snap(originalFocus)
                }
            }
            throwingId = tab.id
            liftedId = tab.id
            leavingId = tab.id
            settleTarget = null
            scope.launch {
                var changed = false
                try {
                    gap.animateTo(1f, spring(stiffness = 500f, visibilityThreshold = 0.002f))
                    val target = focusAfterClosing(index, list.size)
                    closed.add(tab.id)
                    liftedId = null
                    leavingId = null
                    gap.snap(0f)
                    focus.snap(target)
                    changed = true
                    move()
                } finally {
                    throwingId = null
                    if (!changed) move()
                }
            }
        }
        val deckGroupActions = TabGroupActions(
            groups = groupActions.groups,
            onNew = groupActions.onNew,
            onAdd = { tab, card -> leaveDeck(tab) { groupActions.onAdd(tab, card) } },
            onRemove = { tab -> leaveDeck(tab) { groupActions.onRemove(tab) } },
            onAddTabs = groupActions.onAddTabs,
            onRename = groupActions.onRename,
            pinSpaces = groupActions.pinSpaces,
            pinsGroups = groupActions.pinsGroups,
            onPin = groupActions.onPin,
            onColor = groupActions.onColor,
            onUngroup = groupActions.onUngroup,
        )

        val heldSpan = max(deck.screen.width * 0.5f, 1f)
        // A throw upwards: the same 700 points per second iOS asks for, in
        // this screen's pixels. The old 2200 px/s threshold was a different
        // flick on every density.
        val throwVelocity = with(density) { 700.dp.toPx() }

        // The deck's backdrop: the Nebelwald fog, which comes in with the deck.
        // While a card grows into its page the page stays hidden behind it:
        // only the strips above and below the page, which are no part of a
        // card, let the page's own show through as the deck goes.
        Box(Modifier.fillMaxSize()) {
            NebelwaldBackground(
                groupFog = groupActions.fog,
                modifier = Modifier
                    .fillMaxSize()
                    // Read in the draw phase: the deck's reveal never recomposes
                    // the backdrop, it only repaints it.
                    .graphicsLayer { alpha = reveal() },
                dark = zen.isDark,
            )
            if (expandingCardId != null) {
                // The growing card needs the page gone underneath it, so the
                // strip it covers is the backdrop at full strength. Whole
                // pixels: two layers meeting on a fractional edge both blend
                // it, and the page below shows through as a hairline.
                val top = kotlin.math.round(deck.pageFrame.top)
                val bottom = kotlin.math.round(deck.pageFrame.bottom)
                NebelwaldBackground(
                    groupFog = groupActions.fog,
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipRect(top = top, bottom = bottom) {
                                this@drawWithContent.drawContent()
                            }
                        },
                    dark = zen.isDark,
                )
            }
        }

        if (isEmpty) {
            Text(
                stringResource(R.string.kept_empty_message),
                style = MaterialTheme.typography.bodyLarge,
                color = zen.ink.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                lineHeight = 22.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 40.dp)
                    .graphicsLayer { alpha = reveal() },
            )
        }

        // One finger, one decision: sideways moves the deck, up lifts the card
        // under the finger. Both follow the finger and hand its speed on. While
        // a card grows into its page nothing is caught here.
        Box(
            Modifier
                .fillMaxSize()
                .onPlaced { deckCoordinates = it }
                .notesMenuTouch(menuTouch)
                .then(
                    if (interactive) {
                        Modifier.pointerInput(deck.screen, deck.count) {
                            try {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    if (reveal() < 0.99f) return@awaitEachGesture
                                    fun rootOf(position: Offset): Offset =
                                        deckCoordinates?.localToRoot(position) ?: position
                                    val list = current
                                    val touchedIndex = list.indices.reversed().firstOrNull { index ->
                                        deck.frame(index.toFloat(), focus.value).contains(down.position)
                                    }
                                    val downRoot = rootOf(down.position)
                                    val velocity = VelocityTracker()
                                    velocity.addPosition(down.uptimeMillis, downRoot)
                                    var travelled = Offset.Zero
                                    val outcome = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                        var result = DeckTouch.TAP
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            // The system took the touch away: neither
                                            // a tap nor a hold.
                                            if (event.isSystemCancel()) {
                                                result = DeckTouch.LIFTED
                                                break
                                            }
                                            // Consumed before it got here: two fingers
                                            // are turning the deck into the grid.
                                            if (change == null || change.isConsumed) {
                                                result = DeckTouch.LIFTED
                                                break
                                            }
                                            velocity.addPosition(change.uptimeMillis, rootOf(change.position))
                                            travelled = change.position - down.position
                                            if (!change.pressed) {
                                                result = DeckTouch.TAP
                                                break
                                            }
                                            if (travelled.getDistance() > viewConfiguration.touchSlop) {
                                                change.consume()
                                                result = DeckTouch.DRAG
                                                break
                                            }
                                        }
                                        result
                                    }
                                    if (outcome == null) {
                                        // Held still: the card's menu.
                                        touchedIndex?.let {
                                            Haptics.perform(context, Haptics.Kind.SELECTION)
                                            menuTouch.open()
                                            menuCardId = list[it].id
                                        }
                                        while (true) {
                                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                            change.consume()
                                            if (!change.pressed) break
                                        }
                                        return@awaitEachGesture
                                    }
                                    if (outcome == DeckTouch.TAP) {
                                        touchedIndex?.let { index ->
                                            settleTarget = null
                                            // A group opens from where its card is.
                                            if (list[index].group == null) {
                                                scope.launch { focus.animateTo(index.toFloat(), DeckOpenSpring) }
                                            }
                                            currentChooseTab(list[index])
                                        }
                                        return@awaitEachGesture
                                    }
                                    if (outcome != DeckTouch.DRAG) return@awaitEachGesture

                                    val axis = when {
                                        abs(travelled.x) > abs(travelled.y) -> DeckDrag.SIDEWAYS
                                        // A card already leaving is not lifted again.
                                        touchedIndex != null && throwingId == null -> DeckDrag.UP
                                        else -> DeckDrag.IGNORED
                                    }
                                    val startFocus = focus.value
                                    // The last card; with no cards the empty overview's own place.
                                    val last = (list.size - 1).coerceAtLeast(0).toFloat()
                                    if (axis == DeckDrag.UP) liftedId = list[touchedIndex!!].id
                                    // The finger has the deck again: a fling still
                                    // settling is over.
                                    settleTarget = null
                                    var pulledAway = false
                                    // This finger went on from the last card into the
                                    // spaces: the drawer is the one moving now.
                                    var pulledDrawer = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (event.isSystemCancel()) {
                                            pulledAway = true
                                            break
                                        }
                                        if (change == null || change.isConsumed) {
                                            pulledAway = true
                                            break
                                        }
                                        if (!change.pressed) break
                                        change.consume()
                                        velocity.addPosition(change.uptimeMillis, rootOf(change.position))
                                        val moved = change.position - down.position
                                        when (axis) {
                                            DeckDrag.SIDEWAYS -> {
                                                // Past the last card the finger runs on into the
                                                // spaces, which come with it as one row.
                                                val rootX = rootOf(change.position).x
                                                val pull = (startFocus - last) * heldSpan - (rootX - downRoot.x)
                                                val spaces = currentDrawer
                                                // Once the spaces move, the swipe is
                                                // theirs: a finger on the deck must not
                                                // page it behind a card already sliding
                                                // aside, and must not track them twice.
                                                val spacesTakeSwipe =
                                                    spaces != null && (spaces.isTracking || spaces.progress > 0f)
                                                if (spaces != null && (pulledDrawer || pull > 0f)) {
                                                    pulledDrawer = true
                                                    focus.snap(last)
                                                    spaces.track(pull.coerceAtLeast(0f))
                                                } else if (!spacesTakeSwipe) {
                                                    val raw = startFocus - moved.x / heldSpan
                                                    val banded = when {
                                                        raw < 0f -> raw * 0.3f
                                                        raw > last -> last + (raw - last) * 0.3f
                                                        else -> raw
                                                    }
                                                    // The finger's own position, in this frame:
                                                    // no coroutine between the two, so a busy
                                                    // frame cannot make the deck jump back.
                                                    focus.snap(banded)
                                                }
                                            }
                                            DeckDrag.UP -> {
                                                // Up is one to one. Down gives a little and comes back.
                                                val height = moved.y
                                                val shown = if (height < 0f) {
                                                    height
                                                } else {
                                                    with(density) { 70.dp.toPx() } *
                                                        (1f - exp(-height / with(density) { 140.dp.toPx() }))
                                                }
                                                val closing = (max(0f, -shown) / max(deck.cardSize.height * 0.75f, 1f)).coerceAtMost(0.4f)
                                                lift.snap(shown)
                                                gap.snap(closing)
                                            }
                                            DeckDrag.IGNORED -> Unit
                                        }
                                    }
                                    if (pulledAway) {
                                        // No release: the deck goes back to rest on
                                        // the nearest card, none of them lifted.
                                        if (pulledDrawer) currentDrawer?.endTracking(0f)
                                        val rest = kotlin.math.round(focus.value).coerceIn(0f, last)
                                        scope.launch {
                                            launch { focus.animateTo(rest, DeckOpenSpring) }
                                            if (throwingId == null) {
                                                launch { gap.animateTo(0f, spring(visibilityThreshold = 0.002f)) }
                                                lift.animateTo(0f, spring(visibilityThreshold = 1f))
                                                if (throwingId == null) liftedId = null
                                            }
                                        }
                                        return@awaitEachGesture
                                    }
                                    val speed = velocity.calculateVelocity()
                                    when (axis) {
                                        DeckDrag.SIDEWAYS -> {
                                            val spaces = currentDrawer
                                            if (spaces != null && pulledDrawer && spaces.isTracking) {
                                                // The finger lets the spaces go; the deck rests on
                                                // its last card, with no coast of its own.
                                                spaces.endTracking(-speed.x)
                                                focus.snap(last)
                                            } else if (spaces != null && (spaces.isTracking || spaces.progress > 0f)) {
                                                // The spaces own this swipe and settle it
                                                // themselves: no fling of the deck's own.
                                            } else {
                                                val cardsPerSecond = -speed.x / heldSpan
                                                val settled = kotlin.math.round(focus.value)
                                                val coasted = kotlin.math.round(focus.value + cardsPerSecond * 0.18f)
                                                val target = coasted.coerceIn(settled - 4f, settled + 4f).coerceIn(0f, last)
                                                // Told to the spaces, so opening them ends
                                                // this glide on the card it was going to.
                                                val mine = target
                                                settleTarget = mine
                                                scope.launch {
                                                    try {
                                                        focus.animateTo(
                                                            target,
                                                            spring(stiffness = 220f, visibilityThreshold = 0.002f),
                                                            initialVelocity = cardsPerSecond,
                                                        )
                                                    } finally {
                                                        if (settleTarget == mine) settleTarget = null
                                                    }
                                                }
                                            }
                                        }
                                        DeckDrag.UP -> {
                                            val tab = list[touchedIndex!!]
                                            val thrown = speed.y < -throwVelocity
                                            // iOS's distance rule, at this screen's
                                            // card height: past it the card leaves.
                                            val far = lift.value < -deck.throwDistance
                                            if (lift.value < 0f && (thrown || far)) {
                                                Haptics.perform(context, Haptics.Kind.IMPACT)
                                                throwAway(tab, speed.y)
                                            } else {
                                                scope.launch {
                                                    launch { gap.animateTo(0f, spring(stiffness = 400f, visibilityThreshold = 0.002f)) }
                                                    lift.animateTo(
                                                        0f,
                                                        spring(dampingRatio = 0.62f, stiffness = 400f, visibilityThreshold = 1f),
                                                        initialVelocity = speed.y,
                                                    )
                                                    liftedId = null
                                                }
                                            }
                                        }
                                        DeckDrag.IGNORED -> Unit
                                    }
                                }
                            } finally {
                                // A drag the system takes away (a rotation, a
                                // second finger, the app leaving) never reports
                                // its end: the deck goes back to rest instead of
                                // keeping a card half lifted. A card already
                                // thrown away finishes its own way out.
                                if (liftedId != null && throwingId == null) {
                                    liftedId = null
                                    lift.snap(0f)
                                    gap.snap(0f)
                                }
                            }
                        }
                    } else {
                        Modifier
                    },
                )
                .then(cardLayer),
        ) {
            cards.forEachIndexed { index, tab ->
                key(tab.id) {
                    val closing = lifted != null && index != lifted
                    val isExpanding = cardMatchesId(tab, expandingCardId)
                    val menuPage = tabMenuPage(tab)
                    fun place(): Float = if (closing && index > lifted!!) index - gap.value else index.toFloat()
                    fun deckFocus(): Float {
                        if (!closing) return focus.value
                        val closedFocus = focusAfterClosing(lifted!!, cards.size)
                        return focus.value + (closedFocus - focus.value) * gap.value
                    }
                    OpenPageCard(
                        tab = tab,
                        menuPage = menuPage,
                        pages = pages,
                        splitLayout = splitLayout,
                        isCurrent = tab.contains(activeId),
                        hidesPicture = cardMatchesId(tab, hiddenCardId),
                        isExpanding = isExpanding,
                        expansion = expansion,
                        isFrontCard = index == cards.size - 1,
                        width = cardWidth,
                        height = cardHeight,
                        offset = { place() - deckFocus() },
                        reveal = reveal,
                        menuOpen = menuCardId == tab.id,
                        menuTouch = menuTouch,
                        onMenuOpen = {
                            menuTouch.open()
                            menuCardId = tab.id
                        },
                        onMenuDismiss = { menuCardId = null },
                        onOpen = { openCard(tab, index) },
                        spaces = spaces,
                        canPin = signedIn && spaces.isNotEmpty(),
                        pinsIntoFolders = saveKind == SaveKind.PINNED,
                        onClose = {
                            menuCardId = null
                            Haptics.perform(context, Haptics.Kind.IMPACT)
                            throwAway(tab)
                        },
                        onPin = { destination -> onPin(tab, destination) },
                        onShare = { menuPage?.let(onShare) },
                        onBookmark = { menuPage?.let(onBookmark) },
                        onSendToDevice = menuPage?.let { page -> sendToDevice(page, signedIn) { onSendToDevice(page) } },
                        groupActions = deckGroupActions,
                        marked = cardKeys.marked == tab.id,
                        modifier = Modifier
                            .zIndex(index.toFloat())
                            .graphicsLayer {
                                val focused = deckFocus()
                                val spot = place()
                                // A lifted card already counts as gone for the deck's end,
                                // so the others settle once instead of moving again.
                                val resting = deck.frame(spot, focused, max(1f, deck.count - gap.value))
                                val grown = if (isExpanding) expansion() else 0f
                                val left = resting.left * (1f - grown)
                                // Grown all the way, the card is the page: below the status bar.
                                val top = resting.top + (deck.pageFrame.top - resting.top) * grown
                                val frameWidth = resting.width + (deck.screen.width - resting.width) * grown
                                val frameHeight = resting.height + (deck.pageFrame.height - resting.height) * grown
                                val shown = if (spot > focused) min(reveal(), aheadReveal()) else reveal()
                                val away = spot - focused
                                val aside = if (abs(away) < 0.01f || grown > 0f) {
                                    0f
                                } else {
                                    (if (away < 0f) -1f else 1f) * deck.screen.width * 0.75f * (1f - shown)
                                }
                                val scale = frameWidth / max(deck.cardSize.width, 1f)
                                scaleX = scale
                                scaleY = scale
                                translationX = left + frameWidth / 2f - deck.cardSize.width / 2f + aside
                                translationY = top + frameHeight / 2f - deck.cardSize.height / 2f +
                                    (if (tab.id == liftedId) lift.value else 0f)
                                if (tab.id == leavingId) {
                                    alpha = (1f - gap.value).coerceIn(0f, 1f)
                                    // The name stands above the card: no buffer to cut it off.
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }
                            },
                    )
                }
            }
        }
    }
}

/**
 * The grip on the cards' right edge, the deck's and the grid's alike: the
 * cards and the spaces are one row, so the finger goes on from them into the
 * spaces. Only once the overview has come to rest, like the deck's gestures.
 */
@Composable
private fun OverviewDrawerGrip(
    drawer: SpacesDrawerState,
    reveal: () -> Float,
    /** The strip under the page: the grip centres over the cards, above it. */
    bottomBandPx: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val currentReveal by rememberUpdatedState(reveal)
    val settled by remember { derivedStateOf { currentReveal() >= 0.99f } }
    if (!settled) return
    DrawerGrip(
        drawer = drawer,
        modifier = modifier
            .offset(y = with(density) { -(bottomBandPx / 2f).toDp() })
            .zIndex(20f),
    )
}

/**
 * The open pages as Safari's tab grid: two columns of page cards that scroll
 * down, each its picture and its name under it. A long
 * press offers the deck's own actions (pin, copy, share, close). The app
 * switcher's deck and its gestures are left as they are.
 */
@Composable
private fun OpenPagesGrid(
    pages: BrowserPages,
    openTabs: List<OpenTab>,
    activeId: String?,
    /** The card the grid comes up on. */
    startId: String?,
    /** Where it comes up instead, scrolled as the reader left it. */
    startAt: GridStart?,
    /** False while the grid only waits to say where its cells are. */
    shown: Boolean,
    /** The pinch's zoom, on the cards alone. */
    cardLayer: Modifier,
    /** The deck is taking over: a cell that goes leaves its picture to it. */
    keepsPictures: () -> Boolean,
    /**
     * The card the page itself stands in for: its cell keeps its place, empty,
     * while the page flies into it.
     */
    hiddenCardId: String?,
    /** The tapped card, growing out of its cell into the page. */
    expandingCardId: String?,
    expansion: () -> Float,
    gridFrames: GridCardFrames,
    reveal: () -> Float,
    /** Status bar height: the page starts below it. */
    topInsetPx: Float,
    /** The strip under the page, so the grid ends above the dock. */
    bottomBandPx: Float,
    splitLayout: SplitCardLayout,
    spaces: List<ZenSpaces.ZenSpace>,
    /** Signed in and with spaces, the menu offers "Pin to space". */
    canPin: Boolean,
    /** Signed in: a web page's menu offers "Send to Device". */
    signedIn: Boolean,
    pinsIntoFolders: Boolean,
    onOpen: (OpenTab) -> Unit,
    onPin: (OpenTab, PinDestination) -> Unit,
    onShare: (OpenPage) -> Unit,
    /** Opens the bookmark sheet for a card's page. */
    onBookmark: (OpenPage) -> Unit,
    /** Opens the device list for a card's page. */
    onSendToDevice: (OpenPage) -> Unit,
    onMenuShown: (Boolean) -> Unit,
    onCloseTab: (OpenTab) -> Unit,
    groupActions: TabGroupActions,
    cardKeys: CardKeys,
) {
    val zen = LocalZenColors.current
    val density = LocalDensity.current
    // The spaces behind the browser: the grid and they are one row, as the
    // deck and they are.
    val drawer = LocalSpacesDrawer.current
    // The card whose menu is up, as in the deck.
    var menuCardId by remember { mutableStateOf<String?>(null) }
    val menuTouch = remember { MenuTouch() }
    ReportCardMenu(shown = openTabs.any { it.id == menuCardId }, onMenuShown)
    // Every tab keeps its cell, the one the page floats over too: the page
    // lands in it, and the cells around it must not move up to fill it.
    val cells = openTabs
    val currentCells by rememberUpdatedState(cells)
    // The grid lands on the page in use: it can be taller than a screen, and
    // the card that matters must not wait below the fold when it comes up.
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = startAt?.index ?: cells.indexOfFirst { it.id == startId }.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = startAt?.offset ?: 0,
    )
    SideEffect { gridFrames.state = gridState }
    val gridScope = rememberCoroutineScope()
    val context = LocalContext.current
    // Waiting unseen under a pinch, the keys are still the deck's.
    if (shown) SideEffect {
        cardKeys.open = onOpen
        cardKeys.close = { tab ->
            Haptics.perform(context, Haptics.Kind.IMPACT)
            onCloseTab(tab)
            true
        }
        cardKeys.show = { index -> gridScope.launch { gridState.scrollIntoView(index) } }
    }
    val currentDrawer by rememberUpdatedState(drawer)
    val cardReveal: () -> Float = if (shown) reveal else { { 0f } }
    val cellPadding = PageGridGeometry.Margin.dp
    val cellSpacing = PageGridGeometry.ColumnSpacing.dp
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { gridFrames.grid = it }
            .notesMenuTouch(menuTouch)
            // A swipe to the left beside the cards pulls the spaces in. The
            // cards see the touch first and keep the swipes that start on them.
            .pointerInput(Unit) {
                // On the screen: the grid moves aside with the spaces.
                fun rootX(position: Offset): Float = gridFrames.grid?.localToRoot(position)?.x ?: position.x
                val tracker = VelocityTracker()
                var startX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        tracker.resetTracking()
                        startX = rootX(start)
                    },
                    onDragEnd = {
                        currentDrawer?.let { if (it.isTracking) it.endTracking(-tracker.calculateVelocity().x) }
                    },
                    onDragCancel = { currentDrawer?.let { if (it.isTracking) it.endTracking(0f) } },
                ) { change, _ ->
                    val spaces = currentDrawer ?: return@detectHorizontalDragGestures
                    val x = rootX(change.position)
                    tracker.addPosition(change.uptimeMillis, Offset(x, 0f))
                    val pull = startX - x
                    if (pull > 0f || spaces.isTracking) {
                        change.consume()
                        spaces.track(pull.coerceAtLeast(0f))
                    }
                }
            },
    ) {
        if (shown) NebelwaldBackground(
            groupFog = groupActions.fog,
            modifier = Modifier
                .fillMaxSize()
                // While a card grows into its page the fog stays whole behind
                // it; the page takes over in a cut once the card is there.
                .graphicsLayer { alpha = if (expandingCardId != null) 1f else reveal() },
            dark = zen.isDark,
        )
        if (cells.isEmpty()) {
            Text(
                stringResource(R.string.kept_empty_message),
                style = MaterialTheme.typography.bodyLarge,
                color = zen.ink.copy(alpha = 0.65f),
                textAlign = TextAlign.Center,
                lineHeight = 22.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 40.dp)
                    .graphicsLayer { alpha = reveal() },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(GridColumns),
                state = gridState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(cardLayer)
                    .statusBarsPadding(),
                contentPadding = PaddingValues(
                    start = cellPadding,
                    end = cellPadding,
                    // Clear of the Settings button that waits in the corner
                    // (44 dp, 8 dp under the status bar): a tap on the first
                    // row must never open Settings.
                    top = GridTopPadding,
                    // Clear of the dock the overview draws at the bottom.
                    bottom = with(density) { bottomBandPx.toDp() } + 104.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(cellSpacing),
                verticalArrangement = Arrangement.spacedBy(PageGridGeometry.RowSpacing.dp),
            ) {
                items(cells, key = { it.id }) { tab ->
                    val menuPage = tabMenuPage(tab)
                    GridPageCard(
                        // The cards after a closed one move up into its place.
                        modifier = Modifier.animateItem(),
                        tab = tab,
                        menuPage = menuPage,
                        pages = pages,
                        splitLayout = splitLayout,
                        // A card on its way to being the page is not the page.
                        isCurrent = tab.contains(activeId) && !cardMatchesId(tab, expandingCardId),
                        alpha = cardReveal,
                        // A tab gone into a group, or out of one, takes its picture along.
                        keepsPictures = { keepsPictures() || currentCells.none { it.id == tab.id } },
                        // The page itself, or its growing card, stands in for
                        // the picture while it is on its way.
                        hidesPicture = cardMatchesId(tab, hiddenCardId) ||
                            cardMatchesId(tab, expandingCardId),
                        gridFrames = gridFrames,
                        spaces = spaces,
                        canPin = canPin,
                        pinsIntoFolders = pinsIntoFolders,
                        menuOpen = menuCardId == tab.id,
                        menuTouch = menuTouch,
                        onMenuOpen = {
                            menuTouch.open()
                            menuCardId = tab.id
                        },
                        onMenuDismiss = { menuCardId = null },
                        onOpen = {
                            menuCardId = null
                            onOpen(tab)
                        },
                        onPin = { destination -> onPin(tab, destination) },
                        onShare = { menuPage?.let(onShare) },
                        onBookmark = { menuPage?.let(onBookmark) },
                        onSendToDevice = menuPage?.let { page -> sendToDevice(page, signedIn) { onSendToDevice(page) } },
                        onClose = {
                            menuCardId = null
                            onCloseTab(tab)
                        },
                        groupActions = groupActions,
                        marked = cardKeys.marked == tab.id,
                    )
                }
            }
        }
        val flying = expandingCardId?.let { id -> cells.firstOrNull { cardMatchesId(it, id) } }
        val from = remember(expandingCardId) { expandingCardId?.let(gridFrames::bounds) }
        if (flying != null && from != null) {
            GridCardFlight(
                tab = flying,
                pages = pages,
                from = from,
                to = gridFrames.grid?.size?.let {
                    Rect(0f, topInsetPx, it.width.toFloat(), it.height - bottomBandPx)
                } ?: from,
                cornerPx = with(density) { GridCardCorner.toPx() },
                expansion = expansion,
                splitLayout = splitLayout,
            )
        }
    }
}

private const val GridColumns = 2

/** From the status bar to the grid's first row. */
private val GridTopPadding = 64.dp

/** A grid card's corner on screen. */
internal val GridCardCorner = 14.dp

/**
 * Where the grid's cards are, for the browser to fly a page or a split into
 * and out of. Plain fields, not state: the cells write them on every scroll,
 * and only the start of a flight reads them. A normal card is keyed by its
 * page id, which is its tab id; a split card by its split id, with each half's
 * page id also pointing at the same card so callers holding a page find it.
 */
internal class GridCardFrames {
    var grid: LayoutCoordinates? = null
    /** The picture a page flies into: a group's front card. */
    val cells = mutableMapOf<String, LayoutCoordinates>()
    /** A card's whole place, a group's hand included, by tab id. */
    val places = mutableMapOf<String, LayoutCoordinates>()
    var state: LazyGridState? = null

    fun clear() {
        cells.clear()
        places.clear()
    }

    /** A cell's picture in the grid's own space (the browser's screen), unclipped. */
    fun bounds(id: String): Rect? = rect(cells[id])

    fun place(id: String): Rect? = rect(places[id])

    private fun rect(cell: LayoutCoordinates?): Rect? {
        val grid = grid ?: return null
        cell ?: return null
        if (!grid.isAttached || !cell.isAttached) return null
        return grid.localBoundingBoxOf(cell, clipBounds = false).takeIf { it.width > 1f }
    }
}

/** Where a grid is scrolled to, and how many cards show there. */
internal class GridStart(val index: Int, val offset: Int, private val count: Int) {
    fun shows(card: Int): Boolean = card >= index && card < index + count
}

/**
 * A tapped grid card growing out of its cell into the whole page. The picture
 * keeps the page's shape and its top edge, so the cell's crop opens up into
 * the full page as the card grows; the live page takes over under it.
 */
@Composable
private fun GridCardFlight(
    tab: OpenTab,
    pages: BrowserPages,
    from: Rect,
    to: Rect,
    cornerPx: Float,
    expansion: () -> Float,
    splitLayout: SplitCardLayout,
) {
    val surface = MaterialTheme.colorScheme.surface
    val page = tab.primary
    val session = remember(page.id) { pages.session(page.id) }
    val split = tab.split
    fun rect(): Rect {
        val t = expansion()
        return Rect(
            from.left + (to.left - from.left) * t,
            from.top + (to.top - from.top) * t,
            from.right + (to.right - from.right) * t,
            from.bottom + (to.bottom - from.bottom) * t,
        )
    }
    Box(
        Modifier
            .offset { rect().let { IntOffset(it.left.roundToInt(), it.top.roundToInt()) } }
            .layout { measurable, _ ->
                val r = rect()
                val w = r.width.roundToInt().coerceAtLeast(1)
                val h = r.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .then(
                if (tab.isSplit && split != null) {
                    Modifier
                } else {
                    Modifier.graphicsLayer {
                        shape = RoundedCornerShape(cornerPx * (1f - expansion()))
                        clip = true
                    }
                },
            ),
    ) {
        if (tab.isSplit && split != null) {
            SplitCardContent(
                tab = tab,
                pages = pages,
                split = split,
                layout = splitLayout,
                corner = GridCardCorner.value,
                expansion = expansion(),
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                Modifier.layout { measurable, constraints ->
                    val w = constraints.maxWidth
                    // The page's own shape at this width: never shorter than the box.
                    val pageHeight = if (to.width > 0f) (w * to.height / to.width).roundToInt() else constraints.maxHeight
                    val placeable = measurable.measure(Constraints.fixed(w, max(constraints.maxHeight, pageHeight)))
                    layout(w, constraints.maxHeight) { placeable.place(0, 0) }
                },
            ) {
                if (page.isPrivate) {
                    PrivatePageCover()
                } else {
                    OpenPageShot(page = page, session = session, surface = surface)
                }
            }
        }
    }
}

/** The keyboard's mark, shaped like a group's ring, but brighter and never in that group's own color. */
private fun markRing(tab: OpenTab, isDark: Boolean): Color =
    (if (tab.group?.palette == GroupColor.Blue) GroupColor.Orange else GroupColor.Blue).ink(isDark)

/** One page in the grid: its picture and its name. A swipe to the side closes it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridPageCard(
    modifier: Modifier = Modifier,
    tab: OpenTab,
    /** Null for a split: see [tabMenuPage]. */
    menuPage: OpenPage?,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    isCurrent: Boolean,
    /**
     * The cell's share of the overview's fade, read in the draw phase: the
     * tapped card keeps 1 while the rest go.
     */
    alpha: () -> Float,
    keepsPictures: () -> Boolean,
    /** The page, or its growing card, is on its way into or out of this cell. */
    hidesPicture: Boolean,
    gridFrames: GridCardFrames,
    spaces: List<ZenSpaces.ZenSpace>,
    canPin: Boolean,
    pinsIntoFolders: Boolean,
    menuOpen: Boolean,
    menuTouch: MenuTouch,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onOpen: () -> Unit,
    onPin: (PinDestination) -> Unit,
    onShare: () -> Unit,
    onBookmark: () -> Unit,
    /** Null when the page cannot be sent: signed out, private, not a web page. */
    onSendToDevice: (() -> Unit)?,
    onClose: () -> Unit,
    groupActions: TabGroupActions,
    /** The arrow keys are on this card. */
    marked: Boolean = false,
) {
    val zen = LocalZenColors.current
    val context = LocalContext.current
    // Closed with a tap: the same knock a card thrown away gives.
    val closeByHand = {
        Haptics.perform(context, Haptics.Kind.IMPACT)
        onClose()
    }
    val surface = MaterialTheme.colorScheme.surface
    val face = tab.face
    val title = spokenTitle(tab)
    val closeLabel = stringResource(if (tab.group != null) R.string.group_close else R.string.kept_close_page)
    val keptOpenLabel = stringResource(R.string.kept_kept_open)
    // The same words the deck's card says for the page on screen.
    val currentLabel = stringResource(R.string.kept_current_page)
    val corner = GridCardCorner
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val frameKeys = remember(tab.id) {
        if (tab.isSplit) listOf(tab.id) + tab.pages.map { it.id } else listOf(tab.id)
    }
    // A picture dropped while the page was off screen comes back from disk,
    // and a card scrolled out of the grid lets go of its own the way a card
    // far from the deck's focus does.
    // Every page counts, not only those shown: one that joins at the back has
    // a picture to let go of.
    LaunchedEffect(tab.pages.map { it.id }) {
        for (member in tab.shownPages) pages.session(member.id)?.let(pages::loadShot)
        dropHiddenShots(tab, pages)
    }
    val currentShownPages by rememberUpdatedState(tab.shownPages)
    val currentKeepsPictures by rememberUpdatedState(keepsPictures)
    DisposableEffect(tab.id) {
        onDispose {
            frameKeys.forEach { gridFrames.cells.remove(it) }
            gridFrames.places.remove(tab.id)
            if (!currentKeepsPictures()) {
                for (member in currentShownPages) pages.session(member.id)?.let(pages::dropShot)
            }
        }
    }
    // A swipe to either side throws the card away, as on iOS. The spaces are
    // pulled in from beside the cards (see `OpenPagesGrid`).
    val scope = rememberCoroutineScope()
    val swipe = remember(tab.id) { DragValue(0f) }
    val heldScale = heldCardScale(menuOpen)
    var thrown by remember(tab.id) { mutableStateOf(false) }
    val currentOnClose by rememberUpdatedState(onClose)
    val screenWidth = LocalView.current.width.toFloat().coerceAtLeast(1f)

    Column(
        modifier
            .fillMaxWidth()
            // Outside the layer that moves the card, so the finger is read
            // where the cell stands and its speed is the finger's own. Keyed
            // on the width too, so a turned phone throws the card far enough.
            .pointerInput(tab.id, screenWidth) {
                val tracker = VelocityTracker()
                // Where the cell stood and the finger came down, read before
                // the card moves: a card beside the edge needs less of a swipe.
                var cellAtStart: Rect? = null
                var startX = 0f
                fun settle() {
                    val velocity = tracker.calculateVelocity().x
                    val distance = swipe.value
                    val side = if (distance < 0f) -1f else 1f
                    // Only speed in the swipe's own direction: a card thrown
                    // back toward its cell stays.
                    val flicked = abs(distance) > 30.dp.toPx() && velocity * side > 1200f
                    val needed = cellAtStart?.let {
                        GridCardThrow.distance(it, startX, distance < 0f, screenWidth, 40.dp.toPx())
                    } ?: (screenWidth * 0.3f)
                    if (abs(distance) > needed || flicked) {
                        thrown = true
                        Haptics.perform(context, Haptics.Kind.IMPACT)
                        scope.launch {
                            // Closed even if a pinch takes the grid away mid-flight.
                            try {
                                swipe.animateTo(side * screenWidth, tween(200), initialVelocity = velocity)
                            } finally {
                                currentOnClose()
                            }
                        }
                    } else {
                        scope.launch { swipe.animateTo(0f, spring(dampingRatio = 0.8f), velocity) }
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = { down ->
                        tracker.resetTracking()
                        cellAtStart = gridFrames.bounds(tab.id)
                        startX = (cellAtStart?.left ?: 0f) + down.x
                    },
                    onDragEnd = { if (!thrown) settle() },
                    onDragCancel = {
                        if (!thrown) scope.launch { swipe.animateTo(0f, spring(dampingRatio = 0.8f)) }
                    },
                ) { change, delta ->
                    if (thrown) return@detectHorizontalDragGestures
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    swipe.snap(swipe.value + delta)
                }
            }
            .graphicsLayer {
                translationX = swipe.value
                scaleX = heldScale.value
                scaleY = heldScale.value
            }
            .fadeWithRing { alpha() * (1f - min(0.7f, abs(swipe.value) / screenWidth)) },
    ) {
        // The menu sits outside the clipped picture, as it does on a deck card.
        Box(Modifier.fillMaxWidth()) {
            if (tab.group != null) {
                Box(Modifier.matchParentSize()) { GridGroupFan(tab, pages, splitLayout) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    // The page's top, cut to the cell; a sideways split keeps
                    // its own shape so neither half is cropped.
                    .aspectRatio(tabGridAspect(tab, splitLayout))
                    .onGloballyPositioned { gridFrames.places[tab.id] = it }
                    .handWidth(tab, corner.value, spread = { 1f })
                    // The browser flies the page into this picture and grows
                    // it back out of it, so it has to know where it is.
                    .onGloballyPositioned { coordinates ->
                        frameKeys.forEach { gridFrames.cells[it] = coordinates }
                    }
                    // The page itself stands in for the picture on its way.
                    .graphicsLayer { if (hidesPicture) this.alpha = 0f }
                    .then(if (tab.group != null) Modifier.gridHandShadow(shape) else Modifier)
                    .groupRing(if (marked) markRing(tab, zen.isDark) else tab.group?.palette?.ring(zen.isDark), { shape })
                    .clip(shape)
                    .background(surface)
                    .combinedClickable(onClick = onOpen, onLongClick = onMenuOpen)
                    // A card closes with a swipe; for TalkBack that is a
                    // custom action, as on a deck card.
                    .semantics {
                        contentDescription = if (isCurrent) "$title, $currentLabel" else title
                        if (tab.staysOpen) stateDescription = keptOpenLabel
                        customActions = listOf(
                            CustomAccessibilityAction(closeLabel) {
                                closeByHand()
                                true
                            },
                        )
                    },
            ) {
                GridCardPicture(face, pages, splitLayout)
                // A group's color already rings the card; a second ring inside
                // it would read as a double edge.
                if (isCurrent && !marked && tab.group?.palette == null) {
                    Box(Modifier.fillMaxSize().border(2.dp, zen.ink.copy(alpha = 0.7f), shape))
                }
                // A hairline on the card's edge, as the deck's cards carry: a
                // white page on the pale fog would otherwise read as running
                // past the rounded shape it is clipped to.
                Box(
                    Modifier
                        .fillMaxSize()
                        .border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape),
                )
            }
            PageCardMenu(
                expanded = menuOpen,
                tab = tab,
                groupActions = groupActions,
                touch = menuTouch,
                page = menuPage,
                spaces = spaces,
                canPin = canPin,
                pinsIntoFolders = pinsIntoFolders,
                onDismiss = onMenuDismiss,
                onPin = { destination ->
                    onMenuDismiss()
                    onPin(destination)
                },
                onShare = {
                    onMenuDismiss()
                    onShare()
                },
                onBookmark = {
                    onMenuDismiss()
                    onBookmark()
                },
                onSendToDevice = onSendToDevice?.let { send ->
                    {
                        onMenuDismiss()
                        send()
                    }
                },
                keepOpen = tab.staysOpen.takeIf { pages.offersKeepOpen(tab) },
                onToggleKeepOpen = {
                    onMenuDismiss()
                    Haptics.perform(context, Haptics.Kind.SELECTION)
                    pages.store.setStaysOpen(tab, !tab.staysOpen)
                },
                onClose = closeByHand,
            )
        }
        Spacer(Modifier.height(PageGridGeometry.LabelGap.dp))
        GridCardLabel(tab)
    }
}

/** A card's name, the same in the deck and in the grid. */
@Composable
internal fun cardTitle(tab: OpenTab): String =
    tabCardTitle(tab, stringResource(R.string.kept_private_tab), stringResource(R.string.kept_new_page))

/** The name TalkBack reads: it cannot see how many cards a group holds. */
@Composable
internal fun spokenTitle(tab: OpenTab): String =
    if (tab.group == null) cardTitle(tab) else "${cardTitle(tab)} · ${tab.members.size}"

/** Between a kept tab's icon and the edge of the shape around it. */
private fun keptOpenInset(iconSide: Dp): Dp = if (iconSide > 16.dp) 3.dp else 2.dp

/** What the anchor adds to the icon's width. */
private fun keptOpenExtraWidth(iconSide: Dp): Dp = iconSide * 1.05f + keptOpenInset(iconSide)

/**
 * A tab's icon, and for a tab that is kept open an anchor beside it, the two
 * held together by a tinted shape. The shape reaches out past the icon, which
 * stays exactly where it is on every other tab.
 */
@Composable
private fun KeptOpenGroup(staysOpen: Boolean, iconSide: Dp, icon: @Composable () -> Unit) {
    if (!staysOpen) {
        icon()
        return
    }
    val ink = LocalZenColors.current.ink
    val inset = keptOpenInset(iconSide)
    Box(
        Modifier
            .size(width = iconSide + keptOpenExtraWidth(iconSide), height = iconSide)
            .drawBehind {
                val out = inset.toPx()
                // The icon's own corner, carried outwards by the inset: the
                // two curves run parallel.
                drawRoundRect(
                    color = ink.copy(alpha = 0.13f),
                    topLeft = Offset(-out, -out),
                    size = Size(size.width + out, size.height + 2 * out),
                    cornerRadius = CornerRadius(iconSide.toPx() * 0.22f + out),
                )
            },
    ) {
        icon()
        Icon(
            Icons.Outlined.Anchor,
            contentDescription = null,
            tint = ink,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = inset + iconSide * 0.12f)
                .size(iconSide * 0.7f),
        )
    }
}

/** What a grid card shows of its tab: the page, a split's two, or a private one's cover. */
@Composable
internal fun GridCardPicture(
    face: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    loadsPictures: Boolean = true,
) {
    val page = face.primary
    val split = face.split
    if (split != null) {
        SplitCardContent(
            tab = face,
            pages = pages,
            split = split,
            layout = splitLayout,
            corner = GridCardCorner.value,
            loadsPictures = loadsPictures,
            modifier = Modifier.fillMaxSize(),
        )
    } else if (page.isPrivate) {
        PrivatePageCover()
    } else {
        // A cell is not a page's shape: the page fills its width from the top
        // and the cell shows the top of it, the rest cut off, as Safari's tab
        // grid does.
        OpenPageShot(
            page = page,
            session = remember(page.id) { pages.session(page.id) },
            surface = MaterialTheme.colorScheme.surface,
            contentScale = ContentScale.Crop,
        )
    }
}

/** A grid card's icon and name, under its picture. */
@Composable
internal fun GridCardLabel(tab: OpenTab) {
    val page = tab.primary
    val zen = LocalZenColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (tab.group != null) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_group),
                contentDescription = null,
                tint = tab.group.palette?.ink(zen.isDark) ?: zen.ink,
                modifier = Modifier.size(14.dp),
            )
        } else if (page.isPrivate) {
            KeptOpenGroup(tab.staysOpen, 14.dp) {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = null,
                    tint = zen.ink,
                    modifier = Modifier.size(14.dp),
                )
            }
        } else if (page.url.isNotEmpty()) {
            KeptOpenGroup(tab.staysOpen, 14.dp) { Favicon(urlString = page.url, size = 14.dp) }
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = cardTitle(tab),
            style = MaterialTheme.typography.labelMedium,
            color = tab.group?.palette?.ink(zen.isDark) ?: zen.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One page, or one split: the whole screen in small, its icon and name above it. */
@Composable
private fun OpenPageCard(
    tab: OpenTab,
    /** Null for a split: see [tabMenuPage]. */
    menuPage: OpenPage?,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    isCurrent: Boolean,
    hidesPicture: Boolean,
    /** Growing to the whole screen: it casts nothing. */
    isExpanding: Boolean,
    expansion: () -> Float,
    /** Nothing lies on top of this card, so its name has the whole width. */
    isFrontCard: Boolean,
    width: Dp,
    height: Dp,
    offset: () -> Float,
    reveal: () -> Float,
    menuOpen: Boolean,
    menuTouch: MenuTouch,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onOpen: () -> Unit,
    spaces: List<ZenSpaces.ZenSpace>,
    /** Signed in and with spaces, the menu offers "Pin to space". */
    canPin: Boolean,
    pinsIntoFolders: Boolean,
    onClose: () -> Unit,
    onPin: (PinDestination) -> Unit,
    onShare: () -> Unit,
    onBookmark: () -> Unit,
    /** Null when the page cannot be sent: signed out, private, not a web page. */
    onSendToDevice: (() -> Unit)?,
    groupActions: TabGroupActions,
    modifier: Modifier = Modifier,
    flightPicture: Modifier = Modifier,
    /** The arrow keys are on this card. */
    marked: Boolean = false,
) {
    val context = LocalContext.current
    val zen = LocalZenColors.current
    // The tab the card shows, a group's front one.
    val face = tab.face
    val page = face.primary
    val split = face.split
    val title = spokenTitle(tab)
    val currentLabel = stringResource(R.string.kept_current_page)
    val closeLabel = stringResource(if (tab.group != null) R.string.group_close else R.string.kept_close_page)
    val keptOpenLabel = stringResource(R.string.kept_kept_open)
    val session = remember(page.id) { pages.session(page.id) }
    val cornerPx = rememberDeckCardCornerPx()
    val density = LocalDensity.current
    val shape = remember(cornerPx) { RoundedCornerShape(cornerPx) }
    val surface = MaterialTheme.colorScheme.surface

    // Only the cards near the focus hold a picture. Derived, so the card does
    // not recompose with every frame of a swipe, only as it crosses the edge.
    val currentOffset by rememberUpdatedState(offset)
    val near by remember {
        derivedStateOf { currentOffset().let { it > -PICTURE_CARDS_BEHIND && it < PICTURE_CARDS_AHEAD } }
    }
    LaunchedEffect(tab.pages.map { it.id }, near) {
        for (member in tab.shownPages) {
            val shotSession = pages.session(member.id) ?: continue
            if (near) pages.loadShot(shotSession) else pages.dropShot(shotSession)
        }
        dropHiddenShots(tab, pages)
    }

    val heldScale = heldCardScale(menuOpen)
    Box(
        modifier
            .requiredSize(width, height)
            .graphicsLayer {
                scaleX = heldScale.value
                scaleY = heldScale.value
            },
    ) {
        if (tab.group != null) {
            TabGroupFan(
                tab = tab,
                pages = pages,
                splitLayout = splitLayout,
                corner = cornerPx / density.density,
                outline = { shape },
                offset = offset,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(flightPicture)
                .handWidth(tab, cornerPx / density.density)
                .graphicsLayer { alpha = if (hidesPicture) 0f else 1f }
                .groupRing(if (marked) markRing(tab, zen.isDark) else tab.group?.palette?.ring(zen.isDark), { shape }) {
                    if (isExpanding) 1f - expansion() else 1f
                }
                .shadow(
                    elevation = if (isExpanding) 0.dp else 7.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.3f),
                    spotColor = Color.Black.copy(alpha = 0.3f),
                )
                .graphicsLayer {
                    if (split == null) {
                        // Grown to the page, its bottom edge meets the bar's plate
                        // and its top edge the status bar's strip. The top squares
                        // off only over the last stretch: until then it is a card.
                        val grown = if (isExpanding) expansion() else 0f
                        val bottom = cornerPx * (1f - grown)
                        val late = ((grown - 0.7f) / 0.3f).coerceIn(0f, 1f)
                        val top = cornerPx * (1f - late * late * (3f - 2f * late))
                        this.shape = RoundedCornerShape(top, top, bottom, bottom)
                        clip = true
                    } else {
                        // A split cuts itself out, since it grows past the card's bounds.
                        clip = false
                    }
                }
                // The deck's gestures sit on its parent; TalkBack needs them here.
                .semantics {
                    contentDescription = if (isCurrent) "$title, $currentLabel" else title
                    if (tab.staysOpen) stateDescription = keptOpenLabel
                    onClick {
                        onOpen()
                        true
                    }
                    onLongClick {
                        onMenuOpen()
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(closeLabel) {
                            onClose()
                            true
                        },
                    )
                },
        ) {
            if (split != null) {
                SplitCardContent(
                    tab = face,
                    pages = pages,
                    split = split,
                    layout = splitLayout,
                    corner = cornerPx / density.density,
                    expansion = if (isExpanding) expansion() else 0f,
                    loadsPictures = false,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (page.isPrivate) {
                PrivatePageCover()
            } else {
                OpenPageShot(page = page, session = session, surface = surface,
                    contentScale = if (tab.group == null && flightPicture == Modifier) ContentScale.FillWidth else ContentScale.Crop)
            }
            // Cards the deck is not resting on sit a little in the dark, the
            // ones behind more than the one lying on top. On a dark background
            // the shadows hardly show, so the dimming does more of the work.
            val dark = zen.isDark
            Box(
                Modifier
                    .fillMaxSize()
                    .then(if (split != null) Modifier.clip(shape) else Modifier)
                    .drawWithContent {
                        drawRect(Color.Black, alpha = deckCardDim(offset(), dark))
                    },
            )
            // Dark: a faint light rim draws each card's edge over the one below.
            if (dark && !isExpanding) {
                Box(Modifier.fillMaxSize().border(0.75.dp, Color.White.copy(alpha = 0.14f), shape))
            }
        }
        DeckCardHeader(
            tab = tab,
            isFrontCard = isFrontCard,
            cardWidth = width,
            offset = offset,
            // A split's card grows up over its own name, so the name is gone
            // before it would lie on the page.
            reveal = { if (tab.isSplit && isExpanding) (reveal() - 3f).coerceIn(0f, 1f) else reveal() },
        )
        PageCardMenu(
            expanded = menuOpen,
            tab = tab,
            groupActions = groupActions,
            touch = menuTouch,
            page = menuPage,
            spaces = spaces,
            canPin = canPin,
            pinsIntoFolders = pinsIntoFolders,
            onDismiss = onMenuDismiss,
            onPin = { destination ->
                onMenuDismiss()
                onPin(destination)
            },
            onShare = {
                onMenuDismiss()
                onShare()
            },
            onBookmark = {
                onMenuDismiss()
                onBookmark()
            },
            onSendToDevice = onSendToDevice?.let { send ->
                {
                    onMenuDismiss()
                    send()
                }
            },
            keepOpen = tab.staysOpen.takeIf { pages.offersKeepOpen(tab) },
            onToggleKeepOpen = {
                onMenuDismiss()
                Haptics.perform(context, Haptics.Kind.SELECTION)
                pages.store.setStaysOpen(tab, !tab.staysOpen)
            },
            onClose = onClose,
        )
    }
}

/** A card between a group's hand and a deck: it moves, and nothing more. */
@Composable
internal fun FlyingCard(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    width: Dp,
    height: Dp,
    isFrontCard: Boolean,
    offset: () -> Float,
    reveal: () -> Float,
    modifier: Modifier,
    flightPicture: Modifier = Modifier,
) {
    OpenPageCard(
        tab = tab,
        menuPage = tab.primary,
        pages = pages,
        splitLayout = splitLayout,
        isCurrent = false,
        hidesPicture = false,
        isExpanding = false,
        expansion = { 0f },
        isFrontCard = isFrontCard,
        width = width,
        height = height,
        offset = offset,
        reveal = reveal,
        menuOpen = false,
        menuTouch = remember { MenuTouch() },
        onMenuOpen = {},
        onMenuDismiss = {},
        onOpen = {},
        spaces = emptyList(),
        canPin = false,
        pinsIntoFolders = false,
        onClose = {},
        onPin = {},
        onShare = {},
        onBookmark = {},
        onSendToDevice = null,
        groupActions = TabGroupActions.None,
        flightPicture = flightPicture,
        modifier = modifier,
    )
}

/**
 * A group's tabs behind the ones its card shows have no use for a picture,
 * once the cards on their way into it have landed.
 */
private suspend fun dropHiddenShots(tab: OpenTab, pages: BrowserPages) {
    if (tab.group == null) return
    delay(1_000)
    val shown = tab.shownPages.map { it.id }.toSet()
    for (member in tab.pages) {
        if (member.id !in shown) pages.dropShot(member.id)
    }
}

/** A deck card's icon and name, above the card. */
@Composable
internal fun DeckCardHeader(
    tab: OpenTab,
    /** Nothing lies on top of this card, so its name has the whole width. */
    isFrontCard: Boolean,
    cardWidth: Dp,
    offset: () -> Float,
    reveal: () -> Float,
) {
    val zen = LocalZenColors.current
    val page = tab.primary
    val iconSide = 22.dp
    val headerInset = 20.dp
    val iconGap = 8.dp
    Row(
        modifier = Modifier
            .wrapContentSize(unbounded = true, align = Alignment.TopStart)
            .offset(x = headerInset, y = -(iconSide + iconGap))
            .graphicsLayer {
                alpha = reveal() * (1f - (max(0f, -offset() - 1.5f) * 2f).coerceAtMost(1f))
                // Not through a buffer of the row's size: it would cut off the
                // shape around a kept tab's icon, which reaches past the row.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(iconGap),
    ) {
        if (tab.group != null) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_group),
                contentDescription = null,
                tint = tab.group.palette?.ink(zen.isDark) ?: zen.ink,
                modifier = Modifier.size(iconSide),
            )
        } else if (page.isPrivate) {
            KeptOpenGroup(tab.staysOpen, iconSide) {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = null,
                    tint = zen.ink,
                    modifier = Modifier.size(iconSide),
                )
            }
        } else if (page.url.isNotEmpty()) {
            KeptOpenGroup(tab.staysOpen, iconSide) { Favicon(urlString = page.url, size = iconSide) }
        } else {
            Spacer(Modifier.size(iconSide))
        }
        val room = if (isFrontCard) cardWidth - headerInset * 2 else cardWidth * 0.727f - 12.dp
        val anchor = if (tab.staysOpen) keptOpenExtraWidth(iconSide) else 0.dp
        Text(
            text = cardTitle(tab),
            style = MaterialTheme.typography.titleSmall,
            color = tab.group?.palette?.ink(zen.isDark) ?: zen.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = (room - iconSide - anchor - iconGap).coerceAtLeast(0.dp))
                .graphicsLayer {
                    alpha = 1f - (abs(offset()) * 2.5f).coerceAtMost(1f)
                },
        )
    }
}

/**
 * How dark a card lies away from the focus: the ones behind more than the one
 * on top. On a dark background the shadows hardly show, so it does more there.
 */
internal fun deckCardDim(away: Float, dark: Boolean): Float = if (dark) {
    if (away < 0f) min(0.45f, -away * 0.3f) else min(0.26f, away * 0.22f)
} else {
    if (away < 0f) min(0.3f, -away * 0.2f) else min(0.16f, away * 0.14f)
}

/**
 * A private page in the overview, and on its way there: no picture of the
 * site, only the private page's dark surface, its eyes and its name, in the
 * system's own white.
 */
@Composable
internal fun PrivatePageCover(
    modifier: Modifier = Modifier,
    /** Around the part a card shows: the flying page centers its eyes where the card will. */
    contentPadding: PaddingValues = PaddingValues(),
    /** A locked page: the button below the name that brings up the prompt. */
    onUnlock: (() -> Unit)? = null,
) {
    // Laid out at a card's size and only scaled to the size it is shown at, so
    // the name does not shift as the card takes over from the flying page.
    BoxWithConstraints(
        modifier.fillMaxSize().background(PrivatePageDark).padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        val factor = maxWidth / PrivateCoverCardWidth
        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = factor
                scaleY = factor
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_incognito),
                contentDescription = null,
                tint = PrivateInk,
                modifier = Modifier.size(44.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.browser_incognito),
                style = MaterialTheme.typography.titleMedium,
                color = PrivateInk,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (onUnlock != null) {
            // Below the eyes and name, which keep the card's place.
            TextButton(
                onClick = onUnlock,
                modifier = Modifier.offset(y = 39.dp * factor + 40.dp),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                ),
            ) {
                Text(
                    text = stringResource(R.string.private_lock_unlock),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

/** A focused card's width on a phone, where the cover's sizes are drawn at. */
private val PrivateCoverCardWidth = 276.dp

/**
 * The page as it looked when it was last on screen, on its own color; its
 * favicon until then. Only the page: the status bar's strip is not part of a card.
 */
@Composable
internal fun OpenPageShot(
    page: OpenPage,
    session: PageSession?,
    surface: Color,
    /**
     * How the picture sits in the box it is given. A deck card is the page's
     * shape, so the page fills its width and nothing is cut. A grid cell is
     * not: there the picture fills the cell from its top edge, showing the top
     * of the page and cutting the rest, as Safari's tab grid does.
     */
    contentScale: ContentScale = ContentScale.FillWidth,
    modifier: Modifier = Modifier,
) {
    val state = session?.viewModel?.state?.collectAsState()?.value
    val color = state?.siteThemeColor.takeIf { state?.pageError == null } ?: surface
    val shot = session?.shot
    Box(
        modifier
            .fillMaxSize()
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        if (shot != null) {
            Image(
                bitmap = shot,
                contentDescription = null,
                contentScale = contentScale,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (page.url.isNotEmpty()) {
            Favicon(urlString = page.url, size = 36.dp)
        }
    }
}

private enum class CardMenuRow { SEND, GROUP, KEEP_OPEN }

/** Tells the screen while a card's menu is up, and takes it back when the cards go. */
@Composable
internal fun ReportCardMenu(shown: Boolean, onMenuShown: (Boolean) -> Unit) {
    val current by rememberUpdatedState(onMenuShown)
    DisposableEffect(shown) {
        if (shown) current(true)
        onDispose { if (shown) current(false) }
    }
}

/** The held card steps back a little under its menu, as on iOS. */
@Composable
private fun heldCardScale(menuOpen: Boolean): State<Float> {
    val reduceMotion = rememberReducedMotion()
    return animateFloatAsState(
        targetValue = if (menuOpen && !reduceMotion) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = springStiffness(0.35)),
        label = "heldCard",
    )
}

/** The card's "Send to Device", where the page menu would offer it too. */
@Composable
private fun sendToDevice(page: OpenPage, signedIn: Boolean, send: () -> Unit): (() -> Unit)? {
    val browser = LocalDesktopBrowser.current
    return send.takeIf {
        SendToDeviceMenu.isVisible(
            signedIn = signedIn,
            isPrivate = page.privateProfile != null,
            url = page.url,
            browser = browser,
        )
    }
}

/**
 * Long press. What saves or shares the page sits side by side on top, the rest
 * is a list below. Pin offers each space and, for a pin, its folders.
 */
@Composable
private fun PageCardMenu(
    expanded: Boolean,
    tab: OpenTab,
    groupActions: TabGroupActions,
    /** Where the finger was: the menu opens there. */
    touch: MenuTouch,
    /** Null for a split: Pin and the rows for the whole tab are left. */
    page: OpenPage?,
    spaces: List<ZenSpaces.ZenSpace>,
    canPin: Boolean,
    pinsIntoFolders: Boolean,
    onDismiss: () -> Unit,
    onPin: (PinDestination) -> Unit,
    onShare: () -> Unit,
    onBookmark: () -> Unit,
    onSendToDevice: (() -> Unit)?,
    /** Whether the tab is kept open; null hides the row. */
    keepOpen: Boolean?,
    onToggleKeepOpen: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lock by PrivateTabLock.state.collectAsState()
    // A locked private card keeps its page under the cover: no sheet for it.
    // (A popup's lock is its opener's; asking by the page's own id errs on hiding.)
    val locked = page?.privateProfile != null && lock.isLocked(page.id)
    ZenMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        positionProvider = rememberTouchMenuPositionProvider(touch, expanded),
    ) {
        if (tab.group != null) {
            GroupMenuRows(tab, groupActions, onDismiss, onClose)
            return@ZenMenu
        }
        // Remembered in the popup, which lives for one opening and its fade out:
        // the menu goes looking as it did. The switches live in the preferences.
        val showsBookmark = remember(page?.url) {
            page != null && SendToDeviceMenu.isWebAddress(page.url) &&
                BookmarksSaving.effectiveSources(context).isNotEmpty()
        } && !locked
        var pinning by remember { mutableStateOf(false) }
        var grouping by remember { mutableStateOf(false) }
        if (grouping) {
            GroupPickerRows(tab, groupActions, onDismiss)
            return@ZenMenu
        }
        if (pinning) {
            PinSpaceRows(spaces, onPin, foldersOf = { space ->
                // Folders only for a pin: otherwise the save lands as a normal tab.
                if (pinsIntoFolders || space.takesNormalTabs == false) {
                    PinDestinationModel.folderEntries(space)
                } else {
                    emptyList()
                }
            })
            return@ZenMenu
        }
        val hasUrl = !page?.url.isNullOrEmpty()
        val showsPin = canPin && if (tab.isSplit) splitToSave(tab) != null else hasUrl
        // Each action only where it can act, and no group without one.
        val tiles = buildList {
            if (showsPin) {
                add(ZenTile(Icons.Outlined.PushPin, pinLabel(pinsIntoFolders), onClick = { pinning = true }))
            }
            if (hasUrl && showsBookmark) {
                add(ZenTile(Icons.Outlined.BookmarkBorder, stringResource(R.string.bookmark_short), onBookmark))
            }
            if (hasUrl && !locked) {
                add(ZenTile(Icons.Outlined.Share, stringResource(R.string.browser_share), onShare))
            }
        }
        val rows = listOfNotNull(
            CardMenuRow.SEND.takeIf { hasUrl && onSendToDevice != null },
            CardMenuRow.GROUP,
            CardMenuRow.KEEP_OPEN.takeIf { keepOpen != null },
        )
        val rowsIndex = if (tiles.isEmpty()) 0 else 1
        val closeIndex = rowsIndex + 1
        if (tiles.isNotEmpty()) {
            ZenMenuGroup(index = 0, count = closeIndex + 1) { ZenMenuTiles(tiles) }
            ZenMenuGroupGap()
        }
        ZenMenuGroup(index = rowsIndex, count = closeIndex + 1) {
            rows.forEachIndexed { index, row ->
                when (row) {
                    // The one entry a tab has for groups: into one, or out of its own.
                    CardMenuRow.GROUP -> if (tab.groupId != null) {
                        ZenMenuItem(
                            text = { Text(stringResource(R.string.group_remove)) },
                            onClick = {
                                onDismiss()
                                Haptics.perform(context, Haptics.Kind.SELECTION)
                                groupActions.onRemove(tab)
                            },
                            index = index,
                            count = rows.size,
                            leadingIcon = { Icon(Icons.Outlined.LayersClear, contentDescription = null) },
                        )
                    } else {
                        ZenMenuItem(
                            text = { Text(stringResource(R.string.group_add_to)) },
                            onClick = { grouping = true },
                            index = index,
                            count = rows.size,
                            leadingIcon = { Icon(Icons.Outlined.Layers, contentDescription = null) },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = null,
                                )
                            },
                        )
                    }
                    CardMenuRow.SEND -> ZenMenuItem(
                        text = { Text(stringResource(R.string.send_tab_title)) },
                        onClick = { onSendToDevice?.invoke() },
                        index = index,
                        count = rows.size,
                        leadingIcon = { Icon(Icons.Outlined.Devices, contentDescription = null) },
                    )
                    CardMenuRow.KEEP_OPEN -> ZenMenuItem(
                        text = { Text(stringResource(R.string.kept_keep_open)) },
                        onClick = onToggleKeepOpen,
                        index = index,
                        count = rows.size,
                        leadingIcon = { Icon(Icons.Outlined.Anchor, contentDescription = null) },
                        trailingContent = if (keepOpen == true) {
                            { Icon(Icons.Outlined.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        ZenMenuGroupGap()
        CloseCardRow(R.string.kept_close_page, onClose, groupIndex = closeIndex, groupCount = closeIndex + 1)
    }
}

/**
 * What Pin opens: one card per space, the space first, then its folders. The
 * indent sits in the label, so every row's highlight spans the card.
 */
@Composable
private fun PinSpaceRows(
    spaces: List<ZenSpaces.ZenSpace>,
    onPin: (PinDestination) -> Unit,
    foldersOf: (ZenSpaces.ZenSpace) -> List<PinDestinationModel.FolderEntry> = { emptyList() },
) {
    spaces.forEachIndexed { spaceIndex, space ->
        val folders = foldersOf(space)
        if (spaceIndex > 0) ZenMenuGroupGap()
        ZenMenuGroup(index = spaceIndex, count = spaces.size) {
            ZenMenuItem(
                text = { Text(space.name.ifEmpty { stringResource(R.string.share_workspace) }) },
                onClick = { onPin(PinDestination(spaceId = space.id)) },
                index = 0,
                count = folders.size + 1,
                leadingIcon = space.icon?.takeIf { it.isNotEmpty() }?.let { icon ->
                    { ZenIconView(icon = icon, size = 18.dp) }
                },
            )
            folders.forEachIndexed { index, folder ->
                ZenMenuItem(
                    text = {
                        Text(
                            text = "\u2003".repeat(folder.depth) +
                                folder.name.ifEmpty { stringResource(R.string.tabs_folder) },
                        )
                    },
                    onClick = {
                        onPin(PinDestination(spaceId = space.id, folderId = folder.folderId))
                    },
                    index = index + 1,
                    count = folders.size + 1,
                    leadingIcon = {
                        Image(
                            painter = painterResource(R.drawable.ic_folder),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                            modifier = Modifier.size(18.dp),
                        )
                    },
                )
            }
        }
    }
}

/** Pin's title, which reads as a save where the page lands as a normal tab. */
@Composable
private fun pinLabel(pins: Boolean): String =
    stringResource(if (pins) R.string.browser_pin_short else R.string.browser_save_short)

private enum class GroupMenuPage { Actions, Spaces, Colors }

/** A group card's own menu. */
@Composable
internal fun GroupMenuRows(
    tab: OpenTab,
    groupActions: TabGroupActions,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(GroupMenuPage.Actions) }
    if (page == GroupMenuPage.Colors) {
        GroupColorRows(tab.group?.palette, onBack = { page = GroupMenuPage.Actions }) { color ->
            onDismiss()
            Haptics.perform(context, Haptics.Kind.SELECTION)
            groupActions.onColor(tab.id, color?.name?.lowercase())
        }
        return
    }
    if (page == GroupMenuPage.Spaces) {
        // No folders: the group becomes one itself.
        PinSpaceRows(groupActions.pinSpaces, onPin = { destination ->
            onDismiss()
            groupActions.onPin(tab, destination)
        })
        return
    }
    val showsPin = groupActions.pinSpaces.isNotEmpty() && groupToSave(tab) != null
    // What fills or names the group sits side by side on top, as in a tab's
    // menu; the rest is a list below.
    ZenMenuGroup(index = 0, count = 3) {
        ZenMenuTiles(
            listOf(
                ZenTile(Icons.Outlined.Add, stringResource(R.string.group_add_tabs_title), onClick = {
                    onDismiss()
                    groupActions.onAddTabs(tab)
                }),
                ZenTile(Icons.Outlined.Edit, stringResource(R.string.group_rename_short), onClick = {
                    onDismiss()
                    groupActions.onRename(tab)
                }),
            ),
        )
    }
    ZenMenuGroupGap()
    ZenMenuGroup(index = 1, count = 3) {
        val count = if (showsPin) 3 else 2
        if (showsPin) {
            ZenMenuItem(
                text = { Text(pinLabel(groupActions.pinsGroups)) },
                onClick = { page = GroupMenuPage.Spaces },
                index = 0,
                count = count,
                leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                        contentDescription = null,
                    )
                },
            )
            HorizontalDivider(Modifier.padding(horizontal = 12.dp))
        }
        ZenMenuItem(
            text = { Text(stringResource(R.string.group_color)) },
            onClick = { page = GroupMenuPage.Colors },
            index = count - 2,
            count = count,
            leadingIcon = { Icon(Icons.Outlined.Palette, contentDescription = null) },
            trailingContent = {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
            },
        )
        HorizontalDivider(Modifier.padding(horizontal = 12.dp))
        ZenMenuItem(
            text = { Text(stringResource(R.string.group_ungroup)) },
            onClick = {
                onDismiss()
                Haptics.perform(context, Haptics.Kind.SELECTION)
                groupActions.onUngroup(tab)
            },
            index = count - 1,
            count = count,
            leadingIcon = { Icon(Icons.Outlined.LayersClear, contentDescription = null) },
        )
    }
    ZenMenuGroupGap()
    CloseCardRow(R.string.group_close, onClose, groupIndex = 2, groupCount = 3)
}

@Composable
private fun GroupColorRows(selected: GroupColor?, onBack: () -> Unit, onSelect: (GroupColor?) -> Unit) {
    val options = listOf(null) + GroupColor.entries
    val isDark = LocalZenColors.current.isDark
    ZenMenuGroup(index = 0, count = 2) {
        ZenMenuItem(
            text = { Text(stringResource(R.string.common_back)) },
            onClick = onBack,
            index = 0,
            count = 1,
            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null) },
        )
    }
    ZenMenuGroupGap()
    ZenMenuGroup(index = 1, count = 2) {
        options.forEachIndexed { index, color ->
            val chosen = color == selected
            ZenSelectableMenuItem(
                selected = chosen,
                onClick = { onSelect(color) },
                text = { Text(stringResource(color?.title ?: R.string.group_no_color)) },
                index = index,
                count = options.size,
                leadingIcon = {
                    if (color == null) {
                        Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(20.dp))
                    } else {
                        Box(Modifier.size(20.dp).background(color.ring(isDark), CircleShape))
                    }
                },
                trailingContent = if (chosen) ({ ZenMenuCheck() }) else null,
            )
        }
    }
}

/** Where "Add to group" leads: a new group, then those there are, by name. */
@Composable
private fun GroupPickerRows(tab: OpenTab, groupActions: TabGroupActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    fun choose(action: () -> Unit) {
        onDismiss()
        Haptics.perform(context, Haptics.Kind.SELECTION)
        action()
    }
    val count = groupActions.groups.size + 1
    ZenMenuGroup(index = 0, count = 1) {
        ZenMenuItem(
            text = { Text(stringResource(R.string.group_new)) },
            onClick = { choose { groupActions.onNew(tab) } },
            index = 0,
            count = count,
            leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
        )
        groupActions.groups.forEachIndexed { index, card ->
            ZenMenuItem(
                text = { Text(card.group?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                onClick = { choose { groupActions.onAdd(tab, card) } },
                index = index + 1,
                count = count,
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_tab_stack),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
        }
    }
}

/** A card menu's last row, in a group of its own. */
@Composable
private fun CloseCardRow(@StringRes label: Int, onClose: () -> Unit, groupIndex: Int, groupCount: Int) {
    ZenMenuGroup(index = groupIndex, count = groupCount) {
        ZenMenuItem(
            text = { Text(stringResource(label), color = MaterialTheme.colorScheme.error) },
            onClick = onClose,
            index = 0,
            count = 1,
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            colors = zenMenuItemColors(
                textColor = MaterialTheme.colorScheme.error,
                iconColor = MaterialTheme.colorScheme.error,
            ),
        )
    }
}

/**
 * Long press on a link with link previews off: the link's own actions in a
 * dialog, the plain menu the preview card stands in for. An image the link
 * wraps adds its own actions under the link's, in the same dialog.
 */
@Composable
internal fun LinkMenu(
    menu: BrowserHitMenu,
    /** Another app claims the link, so the menu offers it. */
    canOpenInApp: Boolean,
    onOpenInApp: () -> Unit,
    /** Null in the link sheet, which has no tabs. */
    onOpenInNewPage: (() -> Unit)?,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    /** What following the link is called here: a new page, or the same one. */
    @StringRes openLabelRes: Int = R.string.browser_open_in_new_tab,
    /** The image under the finger: its actions come below the link's. */
    saveImage: Boolean = menu.canSaveImage,
    onSaveImage: () -> Unit = {},
    onOpenImageInNewPage: (() -> Unit)? = {},
    onCopyImage: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(menu.title, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                val linkActionCount = 1 + (if (canOpenInApp) 1 else 0) + (if (onOpenInNewPage != null) 1 else 0)
                var linkActionIndex = 0
                ZenMenuGroup(index = 0, count = if (menu.hasImageActions) 2 else 1) {
                    if (onOpenInNewPage != null) {
                        ZenMenuItem(
                            text = { Text(stringResource(openLabelRes)) },
                            onClick = onOpenInNewPage,
                            index = linkActionIndex++,
                            count = linkActionCount,
                        )
                    }
                    // The app that claims the link, right below the browser's
                    // own page: the reader picked this menu on purpose.
                    if (canOpenInApp) {
                        ZenMenuItem(
                            text = { Text(stringResource(R.string.browser_open_in_app)) },
                            onClick = onOpenInApp,
                            index = linkActionIndex++,
                            count = linkActionCount,
                        )
                    }
                    ZenMenuItem(
                        text = { Text(stringResource(R.string.browser_share)) },
                        onClick = onShare,
                        index = linkActionIndex++,
                        count = linkActionCount,
                    )
                }
                if (menu.hasImageActions) {
                    ZenMenuGroupGap()
                    ImageActionRows(
                        menu = menu,
                        saveImage = saveImage,
                        onSaveImage = onSaveImage,
                        onOpenImageInNewPage = onOpenImageInNewPage,
                        onCopyImage = onCopyImage,
                        groupIndex = 1,
                        groupCount = 2,
                    )
                }
            }
        },
        confirmButton = {},
    )
}

/**
 * Long press on an image in a page, with no link around it: its own actions in
 * a dialog. A link peeks in the floating card instead.
 */
@Composable
internal fun ImageMenu(
    menu: BrowserHitMenu,
    onSaveImage: () -> Unit,
    onOpenImageInNewPage: (() -> Unit)?,
    onCopyImage: () -> Unit,
    onDismiss: () -> Unit,
    /** A preview has no browser downloads behind it: it offers no Save. */
    saveImage: Boolean = menu.canSaveImage,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(menu.title, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(Modifier.fillMaxWidth()) {
                ImageActionRows(
                    menu = menu,
                    saveImage = saveImage,
                    onSaveImage = onSaveImage,
                    onOpenImageInNewPage = onOpenImageInNewPage,
                    onCopyImage = onCopyImage,
                    groupIndex = 0,
                    groupCount = 1,
                )
            }
        },
        confirmButton = {},
    )
}

/** The image's rows: save, open and copy, each only where it can act. */
@Composable
private fun ImageActionRows(
    menu: BrowserHitMenu,
    saveImage: Boolean,
    onSaveImage: () -> Unit,
    onOpenImageInNewPage: (() -> Unit)?,
    onCopyImage: () -> Unit,
    /** Where this group sits among the dialog's groups. */
    groupIndex: Int,
    groupCount: Int,
) {
    val imageActions = buildList {
        if (saveImage) add(R.string.browser_image_save to onSaveImage)
        if (menu.canOpenImage && onOpenImageInNewPage != null) add(R.string.browser_image_open to onOpenImageInNewPage)
        if (menu.canCopyImage) add(R.string.browser_image_copy to onCopyImage)
    }
    ZenMenuGroup(index = groupIndex, count = groupCount) {
        imageActions.forEachIndexed { index, (label, action) ->
            ZenMenuItem(
                text = { Text(stringResource(label)) },
                onClick = action,
                index = index,
                count = imageActions.size,
            )
        }
    }
}

internal fun copyLink(context: Context, url: String, haptic: Boolean = true) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("URL", url))
    if (haptic) Haptics.perform(context, Haptics.Kind.SELECTION)
}
