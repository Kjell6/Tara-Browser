package de.kjell.zencompanion.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.chrome
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private const val SplitPickerSpacing = 14f
/** The top band: the group's back button and name above the cards. */
private const val SplitPickerHeaderHeight = 62f
/** How far in from the pane's left edge a group back swipe may come down, in dp. */
private const val SplitPickerBackEdge = 28f

/**
 * The picker's card and control sizes, in dp, from the pane's own bounds.
 * Port of the maths in iOS `SplitPagePicker`.
 */
internal data class SplitPickerMetrics(
    val bottom: Float,
    val topPadding: Float,
    val contentWidth: Float,
    val cardWidth: Float,
    val cardHeight: Float,
    val aspect: Float,
)

internal fun splitPickerMetrics(
    width: Float,
    height: Float,
    pageAspect: Float,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
    safeLeading: Float = 0f,
    safeTrailing: Float = 0f,
): SplitPickerMetrics {
    val bottom = max(16f, if (safeBottom > 0f) safeBottom - 8f else 20f)
    val searchHeight = 46f
    val topPadding = safeTop + SplitPickerHeaderHeight
    val titleHeight = 18f
    val titleGap = 8f
    val aspect = (if (pageAspect.isFinite()) pageAspect else 0.5f).coerceIn(0.25f, 3f)
    val contentWidth = max(0f, width - safeLeading - safeTrailing)
    val maxImageHeight = max(
        72f,
        height - searchHeight - 12f - bottom - topPadding - 4f - titleGap - titleHeight,
    )
    val widthLimit = min(280f, max(96f, (contentWidth - 48f) * 0.72f))
    val imageHeight = max(72f, min(maxImageHeight, widthLimit / aspect))
    val imageWidth = max(72f, imageHeight * aspect)
    return SplitPickerMetrics(
        bottom = bottom,
        topPadding = topPadding,
        contentWidth = contentWidth,
        cardWidth = imageWidth,
        cardHeight = imageHeight,
        aspect = aspect,
    )
}

/** The group's tabs on their way between its card and their own places, in pixels. */
private class SplitPickerFlight(
    val card: OpenTab,
    val place: Offset,
    val tabs: List<OpenTab>,
    val rests: List<Offset>,
)

/** The pictures both rows show. One scrolled away lets go of its own, unless the other still shows it. */
private class SplitPickerPictures(private val pages: BrowserPages) {
    private val counts = HashMap<String, Int>()

    fun show(ids: List<String>) {
        ids.forEach { counts[it] = (counts[it] ?: 0) + 1 }
        ids.mapNotNull(pages::session).forEach(pages::loadShot)
    }

    fun drop(ids: List<String>) {
        for (id in ids) {
            val left = (counts[id] ?: 1) - 1
            if (left > 0) {
                counts[id] = left
            } else {
                counts.remove(id)
                pages.session(id)?.let(pages::dropShot)
            }
        }
    }
}

/** Where a mounted card stands in its row's viewport, in pixels. */
private fun LazyListState.cardLeft(id: String): Float? {
    val info = layoutInfo
    return info.visibleItemsInfo.firstOrNull { it.key == id }?.let { (it.offset - info.viewportStartOffset).toFloat() }
}

/**
 * The picker for a split's second pane: the other open pages as picture
 * cards in the tab switcher's order, the newest at the right where the row
 * starts, and a field for a new address or search. The cards are the tab
 * switcher's cards: the page's own proportions, top-cropped picture, rounded
 * corners and its icon and name below. A tab group is one card, which opens
 * to its tabs. Port of iOS `SplitPagePicker`.
 *
 * All safe-area parameters and [pageAspect] are in dp, the pane's width /
 * height for the cards. [onSearch] only opens the browser's address editor;
 * the field here never takes text itself.
 */
@Composable
internal fun SplitPagePicker(
    pages: BrowserPages,
    excluding: String,
    pageAspect: Float,
    splitLayout: SplitCardLayout,
    /** Back leads out of an open group before it closes the picker. */
    handlesBack: Boolean,
    /** The address bar's drags, for the search field. */
    searchSwipe: PageSwipe,
    modifier: Modifier = Modifier,
    safeTop: Float = 0f,
    safeBottom: Float = 0f,
    safeLeading: Float = 0f,
    safeTrailing: Float = 0f,
    onPickPage: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val zen = LocalZenColors.current
    val scope = rememberCoroutineScope()
    val reduceMotion = rememberReducedMotion()
    val density = LocalDensity.current.density
    val flickVelocityPx = with(LocalDensity.current) { DrawerMotion.FlickVelocity.toPx() }
    val allPages by pages.store.pages.collectAsState()
    val groups by pages.store.groups.collectAsState()
    // The cards stand in the tab switcher's order, which these two decide.
    val switchingOrder by pages.store.switchingOrder.collectAsState()
    val sortOrder by pages.store.sortOrder.collectAsState()
    // As in the tab switcher, a page in a group starts among that group's tabs.
    var groupId by remember(excluding) { mutableStateOf(pages.store.page(excluding)?.groupId) }
    // Nil at the top, and once the group has nothing left to offer.
    val shownGroup = remember(allPages, groups, excluding, groupId) {
        groupId?.takeIf { pages.store.splitChoices(excluding, it).isNotEmpty() }?.let(pages.store::group)
    }
    // The group whose row is there: it stays until its way out is over.
    var innerId by remember(excluding) { mutableStateOf(shownGroup?.id) }
    var flight by remember(excluding) { mutableStateOf<SplitPickerFlight?>(null) }
    /** 0 at the top level, 1 inside a group. */
    val progress = remember(excluding) { Animatable(if (shownGroup != null) 1f else 0f) }
    val pictures = remember(pages) { SplitPickerPictures(pages) }
    val outer = remember(allPages, groups, switchingOrder, sortOrder, excluding) { pages.store.splitChoices(excluding) }
    val inner = remember(allPages, groups, switchingOrder, sortOrder, excluding, innerId) {
        innerId?.let { pages.store.splitChoices(excluding, it) }.orEmpty()
    }
    // The newest tabs are the last ones, as in the tab switcher.
    val outerState = rememberLazyListState(initialFirstVisibleItemIndex = max(0, outer.size - 1))
    val innerState = remember(innerId) { LazyListState(firstVisibleItemIndex = max(0, inner.size - 1)) }

    fun changeLevel(id: String?, next: SplitPickerFlight?) {
        flight = next.takeIf { !reduceMotion }
        groupId = id
        if (id != null) innerId = id
        scope.launch {
            // The cards are on screen where they were first, and go from there.
            withFrameNanos { }
            val spec = when {
                flight == null -> tween(if (reduceMotion) 140 else 200)
                id != null -> GroupOpenSpring
                else -> GroupCloseSpring
            }
            progress.animateTo(if (id != null) 1f else 0f, spec)
            // Cut short by the way back, this is not reached.
            flight = null
            innerId = id
        }
    }

    fun closeGroup() {
        val group = shownGroup ?: return
        val under = flight
        val card = outer.firstOrNull { it.id == group.id }
        val place = outerState.cardLeft(group.id)
        // The row may be scrolled: one card's place gives the others'.
        val known = innerState.layoutInfo.visibleItemsInfo.firstOrNull()
        val next = when {
            // Still on the way in: the same cards turn round.
            under != null -> under
            card == null || place == null || known == null -> null
            else -> {
                val left = (known.offset - innerState.layoutInfo.viewportStartOffset).toFloat()
                val step = known.size + SplitPickerSpacing * density
                SplitPickerFlight(card, Offset(place, 0f), inner, inner.indices.map { Offset(left + step * (it - known.index), 0f) })
            }
        }
        changeLevel(null, next)
    }

    // The group ended while it was open.
    LaunchedEffect(shownGroup == null) {
        if (shownGroup == null && groupId != null) {
            groupId = null
            innerId = null
            flight = null
            progress.snapTo(0f)
        }
    }
    BackHandler(enabled = handlesBack && shownGroup != null) { closeGroup() }
    val currentCloseGroup = rememberUpdatedState(newValue = { closeGroup() })

    val background = remember(zen.background, zen.space) {
        Brush.verticalGradient(listOf(zen.background, zen.space))
    }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(background)
            .semantics { isTraversalGroup = true },
    ) {
        val metrics = splitPickerMetrics(
            width = maxWidth.value,
            height = maxHeight.value,
            pageAspect = pageAspect,
            safeTop = safeTop,
            safeBottom = safeBottom,
            safeLeading = safeLeading,
            safeTrailing = safeTrailing,
        )
        val room = maxWidth.value

        /** Where a group's cards stand before its row has been scrolled. */
        fun rests(count: Int): List<Offset> {
            val step = metrics.cardWidth + SplitPickerSpacing
            val row = step * count - SplitPickerSpacing
            val free = room - safeLeading - safeTrailing - 36f - row
            val start = if (free >= 0f) 18f + safeLeading + free / 2f else room - safeTrailing - 18f - row
            return List(count) { Offset((start + step * it) * density, 0f) }
        }

        fun pick(tab: OpenTab) {
            if (tab.group == null) {
                onPickPage(tab.id)
                return
            }
            if (flight != null) return
            val tabs = pages.store.splitChoices(excluding, tab.id)
            val place = outerState.cardLeft(tab.id)
            changeLevel(tab.id, place?.let { SplitPickerFlight(tab, Offset(it, 0f), tabs, rests(tabs.size)) })
        }

        Column(Modifier.fillMaxSize()) {
            // Both levels in one place: the row outside stays where it was
            // scrolled to while a group is open.
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(
                        if (shownGroup != null) {
                            Modifier.pointerInput(shownGroup.id, room, safeLeading) {
                                // A swipe to the right from the pane's left edge
                                // leads out of the group, as in the tab switcher.
                                awaitEachGesture {
                                    val down = awaitFirstDown(
                                        requireUnconsumed = false,
                                        pass = PointerEventPass.Initial,
                                    )
                                    if (down.position.x > (SplitPickerBackEdge + safeLeading) * density) {
                                        return@awaitEachGesture
                                    }
                                    val tracker = VelocityTracker()
                                    tracker.addPosition(down.uptimeMillis, down.position)
                                    var travel = 0f
                                    var accepted = false
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        if (event.isSystemCancel()) return@awaitEachGesture
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: return@awaitEachGesture
                                        val delta = change.position - down.position
                                        travel = delta.x
                                        if (!accepted && abs(travel) > viewConfiguration.touchSlop) {
                                            if (travel > abs(delta.y)) {
                                                accepted = true
                                            } else {
                                                return@awaitEachGesture
                                            }
                                        }
                                        if (accepted) {
                                            tracker.addPosition(change.uptimeMillis, change.position)
                                            change.consume()
                                        }
                                        if (!change.pressed) break
                                    }
                                    if (!accepted) return@awaitEachGesture
                                    val width = max(1f, room * density)
                                    if (
                                        travel > 0f &&
                                        DrawerMotion.settlesOpen(
                                            false,
                                            travel / width,
                                            tracker.calculateVelocity().x,
                                            flickVelocityPx,
                                        )
                                    ) {
                                        currentCloseGroup.value()
                                    }
                                }
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                SplitPickerRow(
                    outer, outerState, metrics, safeLeading, safeTrailing,
                    modifier = Modifier
                        .graphicsLayer { alpha = (1f - progress.value).coerceIn(0f, 1f) }
                        .then(if (shownGroup != null) Modifier.clearAndSetSemantics { } else Modifier),
                ) { tab ->
                    SplitPickerCard(
                        tab, pages, splitLayout, metrics.cardWidth, metrics.cardHeight, pictures,
                        hidden = { flight?.card?.id == tab.id },
                        onPick = { if (groupId == null) pick(tab) },
                    )
                }
                if (innerId != null) {
                    SplitPickerRow(
                        inner, innerState, metrics, safeLeading, safeTrailing,
                        modifier = Modifier.graphicsLayer {
                            alpha = if (flight != null) 0f else progress.value.coerceIn(0f, 1f)
                        },
                    ) { tab ->
                        SplitPickerCard(
                            tab, pages, splitLayout, metrics.cardWidth, metrics.cardHeight, pictures,
                            hidden = { false },
                            onPick = { if (flight == null && groupId != null) pick(tab) },
                        )
                    }
                }
                flight?.let {
                    SplitPickerFlightCards(it, pages, metrics) { progress.value }
                }
                groups.firstOrNull { it.id == innerId }?.let { group ->
                    SplitPickerGroupHeader(
                        group = group,
                        onBack = ::closeGroup,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(metrics.topPadding.dp)
                            .graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                            .padding(
                                top = safeTop.dp,
                                start = (18f + safeLeading).dp,
                                end = (18f + safeTrailing).dp,
                            ),
                    )
                }
            }
            SplitPickerControls(
                modifier = Modifier.padding(
                    start = (18f + safeLeading).dp,
                    end = (18f + safeTrailing).dp,
                    bottom = metrics.bottom.dp,
                ),
                swipe = searchSwipe,
                onSearch = onSearch,
                onCancel = onCancel,
            )
        }
    }
}

@Composable
private fun SplitPickerRow(
    tabs: List<OpenTab>,
    state: LazyListState,
    metrics: SplitPickerMetrics,
    safeLeading: Float,
    safeTrailing: Float,
    modifier: Modifier,
    card: @Composable (OpenTab) -> Unit,
) {
    LazyRow(
        modifier = modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(
            start = (18f + safeLeading).dp,
            end = (18f + safeTrailing).dp,
            top = metrics.topPadding.dp,
            bottom = 4.dp,
        ),
        // Few cards stand in the middle.
        horizontalArrangement = Arrangement.spacedBy(SplitPickerSpacing.dp, Alignment.CenterHorizontally),
    ) {
        items(tabs, key = { it.id }) { card(it) }
    }
}

/** The cards between a group's hand and their places. [progress] 0 is the hand. */
@Composable
private fun SplitPickerFlightCards(
    flight: SplitPickerFlight,
    pages: BrowserPages,
    metrics: SplitPickerMetrics,
    progress: () -> Float,
) {
    val zen = LocalZenColors.current
    val surface = MaterialTheme.colorScheme.surface
    val density = LocalDensity.current.density
    val shape = remember { RoundedCornerShape(GridCardCorner) }
    val corner = GridCardCorner.value * density
    val width = metrics.cardWidth * density
    val height = metrics.cardHeight * density
    val count = flight.card.members.size
    val handWidth = TabGroupHand.width(count, width, height, corner, 1f)
    val ring = flight.card.group?.palette?.ring(zen.isDark)
    val labelTop = (metrics.topPadding + metrics.cardHeight + 8f).dp
    fun between(from: Float, to: Float): Float = from + (to - from) * progress()
    Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        flight.tabs.forEachIndexed { index, tab ->
            val behind = min((count - 1).coerceIn(0, TabGroupHand.Shown - 1), flight.tabs.size - 1 - index)
            val rest = flight.rests[index]
            key(tab.id) {
                Box(
                    Modifier
                        .zIndex(index.toFloat())
                        .offset(y = metrics.topPadding.dp)
                        .size(metrics.cardWidth.dp, metrics.cardHeight.dp)
                        .graphicsLayer { translationX = between(flight.place.x, rest.x) }
                        .layout { measurable, constraints ->
                            val shown = between(handWidth, width).roundToInt().coerceIn(1, constraints.maxWidth)
                            val card = measurable.measure(Constraints.fixed(shown, constraints.maxHeight))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                card.place(constraints.maxWidth - shown, 0)
                            }
                        }
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = TabGroupHand.angle(behind, 1f) * (1f - progress())
                            val hand = TabGroupHand.scale(behind, handWidth, height, corner, 1f)
                            val scale = between(hand, 1f)
                            scaleX = scale
                            scaleY = scale
                            translationX = TabGroupHand.shift(behind, handWidth, height, corner, hand, 1f) * (1f - progress())
                            translationY = -hand * TabGroupHand.lift(behind, handWidth, corner, 1f) * (1f - progress())
                        }
                        .groupRing(ring, { shape }) { 1f - progress() }
                        .shadow(
                            elevation = 8.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.2f),
                            spotColor = Color.Black.copy(alpha = 0.2f),
                        )
                        .clip(shape)
                        .background(surface)
                        .drawWithContent {
                            drawContent()
                            // As in the tab switcher's fan, the cards behind
                            // darken as they gather; the dim comes up with the hand.
                            val held = (1f - progress()).coerceIn(0f, 1f)
                            if (behind > 0 && held > 0f) {
                                drawRect(
                                    Color.Black,
                                    alpha = deckCardDim(-behind * TabGroupHand.Depth, zen.isDark) * held,
                                )
                            }
                        },
                ) {
                    SplitPickerPage(tab, pages)
                    Box(Modifier.fillMaxSize().border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape))
                }
                // The names change places: the group's goes in the first half
                // of the way in, its tabs' come in the second.
                Box(
                    Modifier
                        .offset(y = labelTop)
                        .width(metrics.cardWidth.dp)
                        .graphicsLayer {
                            translationX = rest.x
                            alpha = (2f * progress() - 1f).coerceIn(0f, 1f)
                        },
                ) { GridCardLabel(tab) }
            }
        }
        Box(
            Modifier
                .offset(y = labelTop)
                .width(metrics.cardWidth.dp)
                .graphicsLayer {
                    translationX = flight.place.x
                    alpha = (1f - 2f * progress()).coerceIn(0f, 1f)
                },
        ) { GridCardLabel(flight.card) }
    }
}

/**
 * The open group above its cards: the way back on the left, as in the tab
 * switcher, and its name in the middle.
 */
@Composable
private fun SplitPickerGroupHeader(
    group: OpenTabGroup,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    val ink = group.palette?.ink(zen.isDark) ?: zen.ink
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .padding(horizontal = 58.dp)
                .semantics(mergeDescendants = true) { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_tab_group),
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = group.name,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SplitPickerButton(
            Icons.AutoMirrored.Outlined.ArrowBack,
            stringResource(R.string.common_back),
            Modifier.align(Alignment.CenterStart),
            onBack,
        )
    }
}

@Composable
private fun SplitPickerControls(
    modifier: Modifier,
    swipe: PageSwipe,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val zen = LocalZenColors.current
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SwipeTouchArea(swipe, allowsUp = true, modifier = Modifier.weight(1f), movesWithPage = true) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(zen.chrome)
                    .clickable(role = Role.Button, onClick = onSearch)
                    .semantics { contentDescription = SplitViewText.searchPlaceholder }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = null,
                    tint = zen.ink.copy(alpha = 0.6f),
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = SplitViewText.searchPlaceholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = zen.ink.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SplitPickerButton(
            Icons.Outlined.Close, stringResource(R.string.common_cancel), Modifier.padding(start = 10.dp), onCancel,
        )
    }
}

@Composable
private fun SplitPickerButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val zen = LocalZenColors.current
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(zen.chrome)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = zen.ink, modifier = Modifier.size(18.dp))
    }
}

/** One card of the picker: a page's picture in its deck shape or a group's hand, icon and name below. */
@Composable
private fun SplitPickerCard(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    widthDp: Float,
    heightDp: Float,
    pictures: SplitPickerPictures,
    /** Its hand is in the air. */
    hidden: () -> Boolean,
    onPick: () -> Unit,
) {
    val zen = LocalZenColors.current
    val surface = MaterialTheme.colorScheme.surface
    val title = spokenTitle(tab)
    val shape = remember { RoundedCornerShape(GridCardCorner) }
    val shown = tab.shownPages.map { it.id }
    DisposableEffect(shown) {
        pictures.show(shown)
        onDispose { pictures.drop(shown) }
    }
    Column(
        modifier = Modifier
            .width(widthDp.dp)
            .graphicsLayer { alpha = if (hidden()) 0f else 1f }
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onPick)
            .semantics { contentDescription = title },
    ) {
        Box(Modifier.size(widthDp.dp, heightDp.dp)) {
            if (tab.group != null) {
                GridGroupFan(tab, pages, splitLayout)
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .handWidth(tab, GridCardCorner.value, spread = { 1f })
                    .groupRing(tab.group?.palette?.ring(zen.isDark), { shape })
                    .shadow(
                        elevation = 8.dp,
                        shape = shape,
                        clip = false,
                        ambientColor = Color.Black.copy(alpha = 0.2f),
                        spotColor = Color.Black.copy(alpha = 0.2f),
                    )
                    .clip(shape)
                    .background(surface),
            ) {
                if (tab.group != null) {
                    GridCardPicture(tab.face, pages, splitLayout, loadsPictures = false)
                } else {
                    SplitPickerPage(tab, pages)
                }
                Box(Modifier.fillMaxSize().border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape))
            }
        }
        Spacer(Modifier.height(8.dp))
        GridCardLabel(tab)
    }
}

/** One page's picture; a private page keeps its site to itself, as in the tab switcher. */
@Composable
private fun SplitPickerPage(tab: OpenTab, pages: BrowserPages) {
    val page = tab.primary
    if (page.isPrivate) {
        PrivatePageCover()
        return
    }
    OpenPageShot(
        page = page,
        session = remember(page.id) { pages.session(page.id) },
        surface = MaterialTheme.colorScheme.surface,
        // Half a split has a half's picture: filled to the card's height it
        // would be far too large.
        contentScale = if (pages.store.splitContaining(page.id) != null) ContentScale.FillWidth else ContentScale.Crop,
    )
}
