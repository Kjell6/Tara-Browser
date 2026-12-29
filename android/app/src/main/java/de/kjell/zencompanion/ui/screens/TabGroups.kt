package de.kjell.zencompanion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.cos
import kotlin.math.sin
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.sync.TabsToSave
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.components.PinDestination
import de.kjell.zencompanion.ui.sheets.ZenSheet
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.Nebelwald
import de.kjell.zencompanion.ui.theme.NebelwaldBackground
import de.kjell.zencompanion.ui.theme.ZenMenu
import de.kjell.zencompanion.ui.theme.ZenSheetTopBar
import de.kjell.zencompanion.util.Haptics
import de.kjell.zencompanion.util.PageTitle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class GroupColor(
    val title: Int, val light: Color, val dark: Color, val lightInk: Color, val darkInk: Color, val fog: Color,
) {
    Red(R.string.group_red, Color(0xFFD8504A), Color(0xFFB8433E), Color(0xFF9E000D), Color(0xFFFDB6AD), Color(0xFFB07D77)),
    Orange(R.string.group_orange, Color(0xFFE08A3C), Color(0xFFB96B26), Color(0xFF7D3400), Color(0xFFFDB883), Color(0xFFAA8364)),
    Green(R.string.group_green, Color(0xFF4F9D68), Color(0xFF3D7F53), Color(0xFF005C27), Color(0xFF72DC8C), Color(0xFF6E9879)),
    Blue(R.string.group_blue, Color(0xFF4688CF), Color(0xFF386FAB), Color(0xFF004D98), Color(0xFF94CCFD), Color(0xFF6F8FB3)),
    Purple(R.string.group_purple, Color(0xFF9168C6), Color(0xFF7551A5), Color(0xFF6800B7), Color(0xFFD8B9FE), Color(0xFF9383AD)),
    Pink(R.string.group_pink, Color(0xFFD05F92), Color(0xFFA94A74), Color(0xFF9B005A), Color(0xFFFDB1CE), Color(0xFFAC7C8F)),
    ;

    fun ring(isDark: Boolean) = if (isDark) dark else light
    fun ink(isDark: Boolean) = if (isDark) darkInk else lightInk
}

internal val OpenTabGroup.palette: GroupColor?
    get() = GroupColor.entries.firstOrNull { it.name.lowercase() == color }

/**
 * Same bottom pivot and rounded bounds as on iOS. Only the exposed width
 * changes. `spread` is 0 for the deck's hand and 1 for the grid's wider one:
 * its cards are small, and spread like the deck's hardly any of those behind
 * would show.
 */
internal object TabGroupHand {
    const val Shown = 3
    const val Depth = 0.5f
    fun angle(behind: Int, spread: Float = 0f) = -(2.25f + 2.75f * spread) * behind
    private fun radians(behind: Int, spread: Float) = -angle(behind, spread) * (Math.PI / 180).toFloat()

    fun scale(behind: Int, w: Float, h: Float, corner: Float, spread: Float = 0f): Float {
        val a = radians(behind, spread)
        val height = max(0f, w - 2 * corner) * sin(a) + max(0f, h - 2 * corner) * cos(a) + 2 * corner
        return min(1f - 0.025f * behind, h / max(1f, height))
    }

    fun width(count: Int, w: Float, h: Float, corner: Float, spread: Float = 0f): Float {
        val last = (count - 1).coerceIn(0, Shown - 1)
        val a = radians(last, spread)
        val scale = scale(last, w, h, corner, spread)
        val lean = scale * ((h - corner) * sin(a) + corner * (1 - cos(a)))
        return ((w - lean) / (0.5f + 0.5f * scale * cos(a))).coerceIn(w * 0.5f, w / (1 + 0.03f * last))
    }

    // A wide, short card loses more height when rotated. Keep its edge visible.
    fun shift(behind: Int, width: Float, height: Float, corner: Float, scale: Float, spread: Float = 0f): Float {
        val a = radians(behind, spread)
        val lean = (height - corner) * sin(a) + corner * (1 - cos(a))
        val visible = scale * (lean + width / 2 * cos(a)) - width / 2
        return min(0f, visible - width * 0.03f * behind)
    }

    fun lift(behind: Int, width: Float, corner: Float, spread: Float = 0f): Float {
        val a = radians(behind, spread)
        return (width / 2 - corner) * sin(a) + corner * (1 - cos(a))
    }

    /** How many cards lie on this one. Those further back than a hand shows lie under its last one. */
    fun behind(index: Int, count: Int): Int = min(Shown - 1, count - 1 - index)
}

/** The pages whose pictures a card shows. A big group shows only its front ones. */
internal val OpenTab.shownPages: List<OpenPage>
    get() = if (group == null) pages else members.takeLast(TabGroupHand.Shown).flatMap { it.pages }

internal fun Modifier.handWidth(
    tab: OpenTab, corner: Float, foot: () -> Float = { 1f }, spread: () -> Float = { 0f },
): Modifier =
    if (tab.group == null) this else layout { measurable, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val width = TabGroupHand.width(tab.members.size, w.toFloat(), h * foot(), corner.dp.toPx(), spread()).roundToInt()
        val card = measurable.measure(Constraints.fixed(width, h))
        layout(w, h) { card.place(w - width, 0) }
    }

/** Draw outside the clipped preview. The pinch outline can be shorter than its box. */
internal fun Modifier.groupRing(
    color: Color?,
    outline: () -> Shape,
    opacity: () -> Float = { 1f },
): Modifier = if (color == null) this else drawWithContent {
    drawContent()
    val edge = outline().createOutline(size, layoutDirection, this) as? Outline.Rounded ?: return@drawWithContent
    val rect = edge.roundRect
    val width = 3.dp.toPx()
    val half = width / 2
    drawRoundRect(
        color = color,
        topLeft = Offset(rect.left - half, rect.top - half),
        size = Size(rect.width + width, rect.height + width),
        cornerRadius = CornerRadius(rect.topLeftCornerRadius.x + half),
        alpha = opacity().coerceIn(0f, 1f),
        style = Stroke(width),
    )
}

/**
 * Fades a card together with the ring around it. A fading layer cuts off what
 * reaches past its edges, so this one is wider than the card on every side.
 */
internal fun Modifier.fadeWithRing(alpha: () -> Float): Modifier = layout { measurable, constraints ->
    val room = RingRoom.roundToPx()
    val card = measurable.measure(constraints.offset(2 * room, 2 * room))
    layout(card.width - 2 * room, card.height - 2 * room) { card.place(-room, -room) }
}.graphicsLayer { this.alpha = alpha() }.padding(RingRoom)

private val RingRoom = 4.dp

/** The cards behind a group's front one. A group of one tab has none. */
@Composable
internal fun TabGroupFan(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    /** The card's corner, in dp, and its shape. */
    corner: Float,
    outline: () -> Shape,
    /** Where the card's foot is, as a share of its box: the hand turns about it. */
    foot: () -> Float = { 1f },
    /** The front card's place in the deck, from its focus. Read in the draw phase, like the rest. */
    offset: () -> Float = { 0f },
    contentScale: ContentScale = ContentScale.Crop,
    /** 0 for the deck's hand, 1 for the grid's (see [TabGroupHand]). */
    spread: () -> Float = { 0f },
) {
    val cards = tab.members.dropLast(1).takeLast(TabGroupHand.Shown - 1)
    val dark = LocalZenColors.current.isDark
    val surface = MaterialTheme.colorScheme.surface
    cards.forEachIndexed { index, member ->
        val behind = cards.size - index
        key(member.id) {
            Box(
                Modifier
                    .fillMaxSize()
                    .handWidth(tab, corner, foot, spread)
                    .graphicsLayer {
                        val radius = corner.dp.toPx()
                        transformOrigin = TransformOrigin(0.5f, foot())
                        rotationZ = TabGroupHand.angle(behind, spread())
                        val scale = TabGroupHand.scale(behind, size.width, size.height * foot(), radius, spread())
                        scaleX = scale
                        scaleY = scale
                        translationX = TabGroupHand.shift(behind, size.width, size.height * foot(), radius, scale, spread())
                        translationY = -scale * TabGroupHand.lift(behind, size.width, radius, spread())
                        shape = outline()
                        clip = false
                        shadowElevation = 7.dp.toPx()
                        ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                        spotShadowColor = Color.Black.copy(alpha = 0.3f)
                    }
                    .groupRing(tab.group?.palette?.ring(dark), outline)
                    .graphicsLayer { shape = outline(); clip = true }
                    .background(surface)
                    .drawWithContent {
                        drawContent()
                        drawRect(Color.Black, alpha = deckCardDim(offset() - behind * TabGroupHand.Depth, dark))
                        // A faint rim draws the card's edge: over the one below in the
                        // dark, and a white page's on the pale fog.
                        drawOutline(
                            outline().createOutline(size, layoutDirection, this),
                            color = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.12f),
                            style = Stroke(1.5.dp.toPx()),
                        )
                    }
                    .clearAndSetSemantics { },
            ) {
                val split = member.split
                val page = member.primary
                if (split != null) {
                    // Both halves fit the part the card shows, as on the front one.
                    Box(
                        Modifier.layout { measurable, constraints ->
                            val height = (constraints.maxHeight * foot()).roundToInt().coerceAtLeast(1)
                            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                        },
                    ) {
                        SplitCardContent(
                            tab = member,
                            pages = pages,
                            split = split,
                            layout = splitLayout,
                            corner = corner,
                            loadsPictures = false,
                        )
                    }
                } else if (page.isPrivate) {
                    PrivatePageCover()
                } else {
                    OpenPageShot(
                        page = page,
                        session = remember(page.id) { pages.session(page.id) },
                        surface = surface,
                        contentScale = contentScale,
                    )
                }
            }
        }
    }
}

/**
 * The way between the deck and a group's own deck: both as they stood when it
 * began. The group's tabs leave its card for their places and gather there
 * again; the other cards make room.
 */
internal class TabGroupFlight(
    val groupId: String,
    val outer: List<OpenTab>,
    val outerFocus: Float,
    val inner: List<OpenTab>,
    val innerFocus: Float,
    /** The same way in the grid; null in the deck. */
    val grid: Grid? = null,
) {
    /**
     * Where every card's picture is in the two grids. The one that is coming
     * up is null until it has laid out its cells.
     */
    class Grid(outer: List<Rect>?, inner: List<Rect>?) {
        var outer by mutableStateOf(outer)
        var inner by mutableStateOf(inner)
    }

    /** Where the group's card is in the deck. */
    val place: Float = outer.indexOfFirst { it.id == groupId }.coerceAtLeast(0).toFloat()
}

/** Everything a tab's or a group's long-press menu can do about groups. */
internal class TabGroupActions(
    /** The groups a tab can go to, the newest first. */
    val groups: List<OpenTab>,
    val onNew: (OpenTab) -> Unit,
    val onAdd: (OpenTab, OpenTab) -> Unit,
    val onRemove: (OpenTab) -> Unit,
    val onAddTabs: (OpenTab) -> Unit,
    val onRename: (OpenTab) -> Unit,
    val onUngroup: (OpenTab) -> Unit,
    /** The spaces a group can be pinned to; without one there is no Pin. */
    val pinSpaces: List<ZenSpaces.ZenSpace> = emptyList(),
    /** Whether a group lands as a pinned one, the setting and the browser considered. */
    val pinsGroups: Boolean = true,
    val onPin: (OpenTab, PinDestination) -> Unit = { _, _ -> },
    val onColor: (String, String?) -> Unit = { _, _ -> },
    /** The open group's fog, clear outside of one. Read in the draw phase. */
    val fog: () -> Color = { Color.Transparent },
) {
    companion object {
        val None = TabGroupActions(emptyList(), {}, { _, _ -> }, {}, {}, {}, {})
    }
}

/**
 * A group as it can go to the desktop: private tabs and those without a web
 * address stay behind. Null when nothing is left.
 */
internal fun groupToSave(tab: OpenTab): TabsToSave? {
    val group = tab.group ?: return null
    val entries = tab.members.mapNotNull { entryToSave(it.pages) }
    if (entries.isEmpty()) return null
    return TabsToSave(TabsToSave.Folder(name = group.name), entries)
}

/** A Split View on its own; null unless both halves can be saved. */
internal fun splitToSave(tab: OpenTab): TabsToSave? {
    if (!tab.isSplit) return null
    val entry = entryToSave(tab.pages)?.takeIf { it.tabs.size == tab.pages.size } ?: return null
    return TabsToSave(folder = null, entries = listOf(entry))
}

private fun entryToSave(pages: List<OpenPage>): TabsToSave.Entry? = pages
    .filter { page ->
        page.privateProfile == null &&
            (page.url.startsWith("http://", ignoreCase = true) || page.url.startsWith("https://", ignoreCase = true))
    }
    .map { TabsToSave.Tab(url = it.url, title = PageTitle.headline(it.title, it.url)) }
    .takeIf { it.isNotEmpty() }
    ?.let { TabsToSave.Entry(tabs = it) }

/** The cards on their way into a group or out of it. [progress] 0 is the hand, 1 the group's deck. */
@Composable
internal fun TabGroupFlightCards(
    flight: TabGroupFlight,
    pages: BrowserPages,
    screen: Size,
    topInsetPx: Float,
    bottomBandPx: Float,
    splitLayout: SplitCardLayout,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val outerDeck = PageDeckGeometry(screen, flight.outer.size, bottomBandPx, topInsetPx, density.density)
    val innerDeck = PageDeckGeometry(screen, flight.inner.size, bottomBandPx, topInsetPx, density.density)
    val size = outerDeck.cardSize
    val width = with(density) { size.width.toDp() }
    val height = with(density) { size.height.toDp() }
    val hand = outerDeck.frame(flight.place, flight.outerFocus)
    val handOffset = flight.place - flight.outerFocus
    val corner = rememberDeckCardCornerPx()
    val handWidth = TabGroupHand.width(flight.inner.size, size.width, size.height, corner)
    val color = flight.outer.firstOrNull { it.id == flight.groupId }?.group?.palette?.ring(LocalZenColors.current.isDark)
    Box(modifier.fillMaxSize().clearAndSetSemantics { }) {
        flight.outer.forEachIndexed { index, tab ->
            if (tab.id == flight.groupId || !showsInDeck(index - flight.outerFocus)) return@forEachIndexed
            val rest = outerDeck.frame(index.toFloat(), flight.outerFocus)
            val side = if (index < flight.place) -1f else 1f
            key(tab.id) {
                FlyingCard(
                    tab, pages, splitLayout, width, height,
                    isFrontCard = index == flight.outer.size - 1,
                    offset = { index - flight.outerFocus },
                    reveal = { 1f },
                    // Those that lie on the group's card go on lying on it.
                    modifier = Modifier.zIndex(
                        if (side < 0f) index.toFloat() else index + flight.inner.size.toFloat(),
                    ).graphicsLayer {
                        val scale = rest.width / max(size.width, 1f)
                        scaleX = scale
                        scaleY = scale
                        translationX = rest.center.x - size.width / 2f + side * screen.width * 1.1f * progress()
                        translationY = rest.center.y - size.height / 2f
                        alpha = (1f - progress()).coerceIn(0f, 1f)
                        // The name and a hand's cards reach past the card: no buffer to cut them off.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                )
            }
        }
        flight.inner.forEachIndexed { index, tab ->
            val behind = TabGroupHand.behind(index, flight.inner.size)
            val rest = innerDeck.frame(index.toFloat(), flight.innerFocus)
            val start = handOffset - behind * TabGroupHand.Depth
            val end = index - flight.innerFocus
            // Under the hand's last card and out of the group's deck alike: never seen.
            if (index < flight.inner.size - TabGroupHand.Shown && !showsInDeck(end)) return@forEachIndexed
            fun between(from: Float, to: Float): Float = from + (to - from) * progress()
            fun rect() = Rect(
                between(hand.left, rest.left), between(hand.top, rest.top),
                between(hand.right, rest.right), between(hand.bottom, rest.bottom),
            )
            key(tab.id) {
                FlyingCard(
                    tab, pages, splitLayout, width, height,
                    isFrontCard = index == flight.inner.size - 1,
                    offset = { between(start, end) },
                    reveal = { (2f * progress() - 1f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .zIndex(flight.place + index)
                        .graphicsLayer {
                            val r = rect()
                            val scale = r.width / max(size.width, 1f)
                            scaleX = scale
                            scaleY = scale
                            translationX = r.center.x - size.width / 2f
                            translationY = r.center.y - size.height / 2f
                        },
                    flightPicture = Modifier
                        .layout { measurable, constraints ->
                            val widthPx = between(handWidth, size.width).roundToInt().coerceIn(1, constraints.maxWidth)
                            val card = measurable.measure(Constraints.fixed(widthPx, constraints.maxHeight))
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                card.place(constraints.maxWidth - widthPx, 0)
                            }
                        }
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = TabGroupHand.angle(behind) * (1f - progress())
                            val scale = between(TabGroupHand.scale(behind, handWidth, size.height, corner), 1f)
                            scaleX = scale
                            scaleY = scale
                            translationX = TabGroupHand.shift(behind, handWidth, size.height, corner, scale) * (1f - progress())
                            translationY = -scale * TabGroupHand.lift(behind, handWidth, corner) * (1f - progress())
                        }
                        .groupRing(color, { RoundedCornerShape(corner) }) { 1f - progress() },
                )
            }
        }
        // The names change places: the group's goes in the first half of the
        // way in, its tabs' come in the second.
        flight.outer.firstOrNull { it.id == flight.groupId }?.let { card ->
            Box(
                Modifier
                    .zIndex((flight.outer.size + flight.inner.size).toFloat())
                    .requiredSize(width, height)
                    .graphicsLayer {
                        val scale = hand.width / max(size.width, 1f)
                        scaleX = scale
                        scaleY = scale
                        translationX = hand.center.x - size.width / 2f
                        translationY = hand.center.y - size.height / 2f
                    },
            ) {
                DeckCardHeader(
                    tab = card,
                    isFrontCard = flight.outer.last().id == card.id,
                    cardWidth = width,
                    offset = { handOffset },
                    reveal = { (1f - 2f * progress()).coerceIn(0f, 1f) },
                )
            }
        }
    }
}

/**
 * The same in the grid: the group's cards between its hand and their cells,
 * over the grid's other cards on their way aside.
 */
@Composable
internal fun TabGroupGridFlightCards(
    flight: TabGroupFlight,
    grid: TabGroupFlight.Grid,
    pages: BrowserPages,
    screen: Size,
    splitLayout: SplitCardLayout,
    activeId: String?,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val near = Rect(0f, -screen.height * 0.25f, screen.width, screen.height * 1.25f)
    val outer = grid.outer
    val inner = grid.inner
    val card = flight.outer.firstOrNull { it.id == flight.groupId }
    // Until the grid outside is measured its cards are out of sight, and the
    // group's own rest in their cells.
    val place = outer?.getOrNull(flight.place.roundToInt())
    fun aside(): Float = progress().coerceIn(0f, 1f)
    Box(
        modifier.fillMaxSize().clearAndSetSemantics { }
            // The grid waits under the flight, unseen: no touch may reach it.
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            },
    ) {
        if (outer != null && place != null) {
            flight.outer.forEachIndexed { index, tab ->
                val slot = outer.getOrNull(index) ?: return@forEachIndexed
                if (tab.id == flight.groupId || !slot.overlaps(near)) return@forEachIndexed
                key(tab.id) {
                    LoadShots(tab, pages)
                    Column(
                        Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .requiredWidth(with(density) { slot.width.toDp() })
                            .graphicsLayer {
                                val away = aside()
                                translationX = slot.left + (slot.center.x - place.center.x) * 0.4f * away
                                translationY = slot.top + (slot.center.y - place.center.y) * 0.4f * away
                                scaleX = 1f - 0.08f * away
                                scaleY = 1f - 0.08f * away
                            }
                            // Gone before the group's cards lie where it was.
                            .fadeWithRing { (1f - 1.6f * aside()).coerceAtLeast(0f) },
                    ) {
                        Box(Modifier.fillMaxWidth().height(with(density) { slot.height.toDp() })) {
                            if (tab.group != null) GridGroupFan(tab, pages, splitLayout)
                            GridFlightPicture(
                                tab, tab.face, pages, splitLayout,
                                isCurrent = tab.contains(activeId) && tab.group?.palette == null,
                            )
                        }
                        Spacer(Modifier.height(PageGridGeometry.LabelGap.dp))
                        GridCardLabel(tab)
                    }
                }
            }
            if (card != null) {
                GridFlightLabel(card, place.width, { place }) { 1f - 2f * progress() }
            }
        }
        val count = flight.inner.size
        flight.inner.forEachIndexed { index, tab ->
            val rest = inner?.getOrNull(index)
            // Under the hand's last card and off the group's grid alike: never seen.
            if (index < count - TabGroupHand.Shown && rest?.overlaps(near) != true) return@forEachIndexed
            val from = place ?: rest ?: return@forEachIndexed
            val to = rest ?: from
            fun rect() = lerp(from, to, progress())
            key(tab.id) {
                LoadShots(tab, pages)
                GridHandCard(
                    tab, pages, splitLayout, count, TabGroupHand.behind(index, count),
                    card?.group?.palette, tab.contains(activeId), ::rect, progress,
                    Modifier.zIndex(index + 1f),
                )
                // The names change places: the tabs' come in the second half.
                GridFlightLabel(tab, to.width, ::rect, Modifier.zIndex(index + 1f)) { 2f * progress() - 1f }
            }
        }
    }
}

@Composable
private fun LoadShots(tab: OpenTab, pages: BrowserPages) {
    LaunchedEffect(tab.id) { for (page in tab.shownPages) pages.session(page.id)?.let(pages::loadShot) }
}

/** The cards behind a group's front one, as a grid cell has them. */
@Composable
internal fun GridGroupFan(tab: OpenTab, pages: BrowserPages, splitLayout: SplitCardLayout) {
    val shape = remember { RoundedCornerShape(GridCardCorner) }
    TabGroupFan(
        tab = tab,
        pages = pages,
        splitLayout = splitLayout,
        corner = GridCardCorner.value,
        outline = { shape },
        spread = { 1f },
    )
}

/** The front card's shadow on those behind it, in the grid. */
internal fun Modifier.gridHandShadow(outline: Shape, share: () -> Float = { 1f }): Modifier = graphicsLayer {
    shape = outline
    clip = false
    shadowElevation = GridHandElevation.toPx() * share()
    ambientShadowColor = Color.Black.copy(alpha = 0.3f)
    spotShadowColor = Color.Black.copy(alpha = 0.3f)
}

internal val GridHandElevation = 6.dp

/** A resting grid card's picture without its touch. */
@Composable
private fun GridFlightPicture(
    tab: OpenTab,
    face: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    isCurrent: Boolean,
) {
    val zen = LocalZenColors.current
    val shape = remember { RoundedCornerShape(GridCardCorner) }
    Box(
        Modifier
            .fillMaxSize()
            .handWidth(tab, GridCardCorner.value, spread = { 1f })
            .then(if (tab.group != null) Modifier.gridHandShadow(shape) else Modifier)
            .groupRing(tab.group?.palette?.ring(zen.isDark), { shape })
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface),
    ) {
        GridCardPicture(face, pages, splitLayout, loadsPictures = false)
        if (isCurrent) Box(Modifier.fillMaxSize().border(2.dp, zen.ink.copy(alpha = 0.7f), shape))
        Box(Modifier.fillMaxSize().border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape))
    }
}

/** One of a group's tabs between its hand in the grid and a cell of its own. */
@Composable
private fun GridHandCard(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    count: Int,
    behind: Int,
    color: GroupColor?,
    isCurrent: Boolean,
    rect: () -> Rect,
    progress: () -> Float,
    modifier: Modifier,
) {
    val zen = LocalZenColors.current
    val shape = remember { RoundedCornerShape(GridCardCorner) }
    val corner = with(LocalDensity.current) { GridCardCorner.toPx() }
    // An opening spring runs a little past its end; the card's cut must not.
    fun held(): Float = 1f - progress().coerceIn(0f, 1f)
    fun handWidth(r: Rect): Float = TabGroupHand.width(count, r.width, r.height, corner, 1f)
    Box(
        modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .graphicsLayer {
                translationX = rect().left
                translationY = rect().top
            }
            .layout { measurable, _ ->
                val r = rect()
                val w = r.width.roundToInt().coerceAtLeast(1)
                val h = r.height.roundToInt().coerceAtLeast(1)
                val shown = (r.width + (handWidth(r) - r.width) * held()).roundToInt().coerceIn(1, w)
                val placeable = measurable.measure(Constraints.fixed(shown, h))
                layout(w, h) { placeable.place(w - shown, 0) }
            }
            .graphicsLayer {
                val r = rect()
                val hand = handWidth(r)
                val scale = TabGroupHand.scale(behind, hand, r.height, corner, 1f)
                val held = held()
                transformOrigin = TransformOrigin(0.5f, 1f)
                rotationZ = TabGroupHand.angle(behind, 1f) * held
                scaleX = 1f + (scale - 1f) * held
                scaleY = scaleX
                translationX = TabGroupHand.shift(behind, hand, r.height, corner, scale, 1f) * held
                translationY = -scale * TabGroupHand.lift(behind, hand, corner, 1f) * held
            }
            .gridHandShadow(shape, ::held)
            .groupRing(color?.ring(zen.isDark), { shape }, ::held)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .drawWithContent {
                drawContent()
                val held = held()
                drawRect(Color.Black, alpha = deckCardDim(-behind * TabGroupHand.Depth, zen.isDark) * held)
                val outline = shape.createOutline(size, layoutDirection, this)
                // Half of a line on the edge is cut off with the card.
                if (behind > 0) {
                    drawOutline(
                        outline,
                        color = if (zen.isDark) Color.White.copy(alpha = 0.14f * held) else Color.Black.copy(alpha = 0.12f * held),
                        style = Stroke(1.5.dp.toPx()),
                    )
                }
                drawOutline(
                    outline,
                    color = zen.ink.copy(alpha = 0.08f * if (behind > 0) 1f - held else 1f),
                    style = Stroke(1.dp.toPx()),
                )
                if (isCurrent) drawOutline(outline, zen.ink.copy(alpha = 0.7f * (1f - held)), style = Stroke(4.dp.toPx()))
            },
    ) {
        GridCardPicture(tab, pages, splitLayout, loadsPictures = false)
    }
}

/** A card's name under the place its picture has right now. */
@Composable
private fun GridFlightLabel(
    tab: OpenTab,
    width: Float,
    rect: () -> Rect,
    modifier: Modifier = Modifier,
    opacity: () -> Float,
) {
    Box(
        modifier
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .requiredWidth(with(LocalDensity.current) { width.toDp() })
            .graphicsLayer {
                translationX = rect().left
                translationY = rect().bottom + PageGridGeometry.LabelGap.dp.toPx()
                alpha = opacity().coerceIn(0f, 1f)
                // The shape around a kept tab's icon reaches past this box.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
    ) { GridCardLabel(tab) }
}

/** Above the deck, inside a group: the way back out of it, and its name, which opens the group's menu. */
@Composable
internal fun TabGroupBar(
    name: String,
    onBack: () -> Unit,
    onMenuShown: (Boolean) -> Unit,
    /** The menu's rows; they get what closes the menu. */
    menu: @Composable (dismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    var menuOpen by remember { mutableStateOf(false) }
    ReportCardMenu(shown = menuOpen, onMenuShown)
    Box(modifier.fillMaxWidth().height(DockSide)) {
        Box(
            Modifier
                .align(Alignment.Center)
                // Clear of the back button, and of the gear across from it.
                .padding(horizontal = DockSide + 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(DockSide)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { menuOpen = true }
                    .padding(start = 14.dp, end = 8.dp)
                    .semantics { heading() },
            ) {
                Text(
                    text = name,
                    color = zen.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = zen.ink,
                    modifier = Modifier.padding(start = 2.dp).size(22.dp),
                )
            }
            ZenMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                menu { menuOpen = false }
            }
        }
        DockButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            description = stringResource(R.string.browser_back),
            tint = zen.ink,
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart),
        )
    }
}

/**
 * "Add tabs": the open tabs in no group as the tab switcher's own grid. A tap
 * picks a card instead of opening it. Port of iOS `AddTabsSheet`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddTabsSheet(
    tabs: List<OpenTab>,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    onAdd: (List<OpenTab>) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val zen = LocalZenColors.current
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    // A page can close itself while the sheet is up.
    val picked = tabs.filter { it.id in chosen }
    ZenSheet(
        onDismiss = onClose,
        skipPartiallyExpanded = true,
        containerColor = Nebelwald.base(zen.isDark),
        // The handle and the navigation bar lie on the backdrop as well.
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        Box(Modifier.fillMaxSize()) {
            // The switcher's own: white pages would be lost on a white sheet.
            NebelwaldBackground()
            Column(Modifier.fillMaxSize()) {
                BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
                ZenSheetTopBar(
                    title = stringResource(R.string.group_add_tabs_title),
                    onClose = onClose,
                    closeLabel = stringResource(R.string.common_cancel),
                    actions = {
                        if (tabs.isNotEmpty()) {
                            Button(
                                onClick = {
                                    onAdd(picked)
                                    onClose()
                                },
                                enabled = picked.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(
                                    if (picked.isEmpty()) {
                                        stringResource(R.string.group_add)
                                    } else {
                                        stringResource(R.string.group_add_count, picked.size)
                                    },
                                )
                            }
                        }
                    },
                )
                if (tabs.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(R.string.group_add_empty_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = zen.ink,
                        )
                        Text(
                            stringResource(R.string.group_add_empty_message),
                            style = MaterialTheme.typography.bodyLarge,
                            color = zen.ink,
                            textAlign = TextAlign.Center,
                        )
                    }
                    return@Column
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(PageGridGeometry.Columns),
                    // The newest tabs are the last ones, as in the switcher.
                    state = rememberLazyGridState(initialFirstVisibleItemIndex = tabs.lastIndex),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = PageGridGeometry.Margin.dp,
                        top = PageGridGeometry.RowSpacing.dp,
                        end = PageGridGeometry.Margin.dp,
                        bottom = PageGridGeometry.RowSpacing.dp +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(PageGridGeometry.ColumnSpacing.dp),
                    verticalArrangement = Arrangement.spacedBy(PageGridGeometry.RowSpacing.dp),
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        PickableTabCard(
                            tab = tab,
                            pages = pages,
                            splitLayout = splitLayout,
                            isChosen = tab.id in chosen,
                            onToggle = {
                                Haptics.perform(context, Haptics.Kind.SELECTION)
                                chosen = if (tab.id in chosen) chosen - tab.id else chosen + tab.id
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A grid card that is picked with a tap. */
@Composable
private fun PickableTabCard(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    isChosen: Boolean,
    onToggle: () -> Unit,
) {
    val zen = LocalZenColors.current
    val title = cardTitle(tab)
    val shape = RoundedCornerShape(GridCardCorner)
    DisposableEffect(tab.id) {
        // The pictures this card brings into memory. Others belong to the
        // switcher under the sheet, which shows them still.
        val loaded = tab.pages.mapNotNull { pages.session(it.id) }.filter { it.shot == null }
        loaded.forEach(pages::loadShot)
        onDispose {
            // A tab that was added is the group's card to show now.
            for (session in loaded) {
                if (pages.store.page(session.id)?.groupId == null) pages.dropShot(session)
            }
        }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .toggleable(
                value = isChosen,
                interactionSource = null,
                indication = null,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .clearAndSetSemantics {
                contentDescription = title
                role = Role.Checkbox
                toggleableState = ToggleableState(isChosen)
                onClick {
                    onToggle()
                    true
                }
            },
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(tabGridAspect(tab, splitLayout))
                .drawBehind {
                    if (!isChosen) return@drawBehind
                    // The ring lies around the picture with a gap, so it shows on every page.
                    val width = RingWidth.toPx()
                    val out = RingGap.toPx() + width / 2f
                    drawRoundRect(
                        color = zen.accent,
                        topLeft = Offset(-out, -out),
                        size = Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = CornerRadius(GridCardCorner.toPx() + out),
                        style = Stroke(width),
                    )
                },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surface),
            ) {
                GridCardPicture(tab, pages, splitLayout, loadsPictures = false)
                Box(Modifier.fillMaxSize().border(0.5.dp, zen.ink.copy(alpha = 0.08f), shape))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    // Light with a dark edge while empty: on a white page a dark
                    // one would look like a filled dot.
                    .background(if (isChosen) zen.accent else Color.White.copy(alpha = 0.75f), CircleShape)
                    .border(2.dp, if (isChosen) zen.paper else Color.Black.copy(alpha = 0.45f), CircleShape),
            ) {
                if (isChosen) {
                    Icon(
                        imageVector = Icons.Outlined.Check,
                        contentDescription = null,
                        tint = zen.paper,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(PageGridGeometry.LabelGap.dp))
        GridCardLabel(tab)
    }
}

private val RingGap = 3.dp
private val RingWidth = 3.dp

@Composable
internal fun RenameGroupDialog(group: OpenTabGroup, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember(group.id) { mutableStateOf(group.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text(stringResource(R.string.group_name)) },
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onRename(name)
                    onDismiss()
                },
            ) { Text(stringResource(R.string.common_done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
