package de.kjell.zencompanion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.lerp
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.TabLayout
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.PrivatePageDark
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How far a grid card has to be swiped to close (port of iOS `GridCardThrow`).
 * A card beside the screen's edge has little room that way: there it is
 * enough to push it about half out, or most of the way the finger has left.
 */
internal object GridCardThrow {
    fun distance(cell: Rect, startX: Float, toLeft: Boolean, screenWidth: Float, minimum: Float): Float {
        val full = screenWidth * 0.3f
        val edge = if (toLeft) cell.left else screenWidth - cell.right
        val halfOut = max(0f, edge) + cell.width * 0.45f
        val fingerRoom = max(0f, if (toLeft) startX else screenWidth - startX)
        return minOf(full, halfOut, max(minimum, fingerRoom * 0.7f))
    }
}

/**
 * The pinch that turns the app switcher into the grid and back, as plain
 * numbers: how far the cards follow the fingers, and when they snap over
 * (port of iOS `TabLayoutPinch`).
 */
internal object TabLayoutPinch {
    /** Fingers together this far turns the app switcher into the grid. */
    const val SnapIn = 0.68f

    /** Fingers apart this far turns the grid into the app switcher. */
    const val SnapOut = 1.4f

    /** The least a quick pinch has to cover to snap on its speed alone. */
    private const val FlickTravel = 0.1f

    /** How far ahead a release looks, in seconds at the fingers' speed. */
    private const val FlickReach = 0.16f

    /** One to one toward the other layout, a little give the other way. */
    fun zoom(from: TabLayout, magnification: Float): Float {
        val past = magnification - 1f
        return when (from) {
            TabLayout.APP_SWITCHER -> if (past <= 0f) max(0.4f, magnification) else 1f + give(past)
            TabLayout.GRID -> if (past >= 0f) min(2.2f, magnification) else 1f - give(-past)
        }
    }

    private fun give(past: Float) = 0.08f * (1f - exp(-past * 2f))

    /** Far enough to snap while the fingers are still down. */
    fun snaps(from: TabLayout, magnification: Float): Boolean =
        if (from == TabLayout.APP_SWITCHER) magnification <= SnapIn else magnification >= SnapOut

    /** A short, quick pinch that lets go early counts by where it was heading. */
    fun snapsOnRelease(from: TabLayout, magnification: Float, velocity: Float): Boolean {
        val travelled = if (from == TabLayout.APP_SWITCHER) 1f - magnification else magnification - 1f
        return travelled >= FlickTravel && snaps(from, magnification + velocity * FlickReach)
    }
}

/**
 * Where the grid's cards are, the measured cells as they are and the others
 * carried on from them in the same rhythm (port of iOS `PageGridGeometry`).
 */
internal class PageGridGeometry(
    private val width: Float,
    private val density: Float,
    /** Where the first row starts with the grid scrolled to its top. */
    private val top: Float = 0f,
) {
    private val cellWidth = max(1f, (width - (Margin * 2 + ColumnSpacing) * density) / 2f)

    /** [aspects] are the cards' own shapes: a sideways split's cell is lower than a page's. */
    fun slots(count: Int, known: Map<Int, Rect>, aspects: List<Float> = emptyList()): List<Rect> {
        fun height(index: Int): Float = cellWidth / (aspects.getOrNull(index) ?: Aspect)
        val total = max(0, count)
        val rowHeights = (0 until total).chunked(Columns) { row -> row.maxOf(::height) }
        val first = known.keys.minOrNull()
        val last = known.keys.maxOrNull()
        val anchorRow = (first ?: 0) / Columns
        val anchorTop = first?.let { known.getValue(it).top } ?: top
        val lastRow = (last ?: 0) / Columns
        // Two measured rows give the true distance between rows; large type
        // makes the names taller.
        val between = if (last != null && lastRow > anchorRow && lastRow < rowHeights.size) {
            val pictures = rowHeights.subList(anchorRow, lastRow).sum()
            (known.getValue(last).top - anchorTop - pictures) / (lastRow - anchorRow)
        } else {
            (LabelGap + LabelHeight + RowSpacing) * density
        }
        fun rowTop(row: Int): Float = if (row >= anchorRow) {
            anchorTop + rowHeights.subList(anchorRow, row).sumOf { (it + between).toDouble() }.toFloat()
        } else {
            anchorTop - rowHeights.subList(row, anchorRow).sumOf { (it + between).toDouble() }.toFloat()
        }
        return List(total) { index ->
            known[index] ?: Rect(
                Offset(
                    Margin * density + (index % Columns) * (cellWidth + ColumnSpacing * density),
                    rowTop(index / Columns),
                ),
                Size(cellWidth, height(index)),
            )
        }
    }

    companion object {
        const val Columns = 2
        /** In dp. */
        const val Margin = 24f
        const val ColumnSpacing = 16f
        const val RowSpacing = 18f
        const val LabelGap = 6f
        private const val LabelHeight = 16f
        /**
         * The top of the page, shorter than the page itself, so more rows fit
         * on the screen.
         */
        const val Aspect = 0.8f

        /** The slot under a point, or the one closest to it. */
        fun nearest(point: Offset, slots: List<Rect>): Int? = slots.indices.minByOrNull { index ->
            val rect = slots[index]
            val dx = maxOf(rect.left - point.x, 0f, point.x - rect.right)
            val dy = maxOf(rect.top - point.y, 0f, point.y - rect.bottom)
            dx * dx + dy * dy
        }
    }
}

/**
 * One turn from one layout into the other: where each card is in the grid, and
 * the deck's focus, both fixed for the length of the move.
 */
internal class TabLayoutMorph(val focus: Float, val slots: Map<String, Rect>)

/**
 * Two fingers anywhere on the overview. Read before the cards see the touch
 * (the initial pass): from the moment a second finger is down the events arrive
 * there consumed, which ends a scroll, a swipe or a press already under way,
 * and neither finger can tap or throw a card until both have left.
 */
internal suspend fun PointerInputScope.detectTabLayoutPinch(
    /** Where the fingers are. False: this pinch does nothing. */
    onStart: (Offset) -> Boolean,
    /**
     * [zoom] starts at 1 where the pinch was recognized, so the cards do not
     * jump by the touch slop; [magnification] counts from where the fingers
     * landed, so that stretch is not lost on the way to the snap.
     */
    onChange: (zoom: Float, magnification: Float) -> Unit,
    /** The spread's speed per second; null when the system took the touches away. */
    onEnd: (magnification: Float, velocity: Float?) -> Unit,
) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    var landed = 0f
    var base = 0f
    var magnification = 1f
    var pinching = false
    var ended = false
    var refused = false
    var twoFingers = false
    val velocity = VelocityTracker()
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val fingers = event.changes.filter { it.pressed }
            if (event.isSystemCancel()) break
            if (fingers.size > 1) twoFingers = true
            if (twoFingers) event.changes.forEach { it.consume() }
            if (fingers.size < 2) {
                if (pinching && !ended) {
                    ended = true
                    onEnd(magnification, velocity.calculateVelocity().x)
                }
                landed = 0f
                if (fingers.isEmpty()) break
                continue
            }
            if (ended || refused) continue
            val first = fingers[0].position
            val second = fingers[1].position
            val spread = max(1f, (first - second).getDistance())
            if (!pinching) {
                if (landed == 0f) landed = spread
                if (abs(spread - landed) <= viewConfiguration.touchSlop) continue
                if (!onStart((first + second) / 2f)) {
                    refused = true
                    continue
                }
                pinching = true
                base = spread
            }
            magnification = spread / landed
            velocity.addPosition(event.changes[0].uptimeMillis, Offset(magnification, 0f))
            onChange(spread / base, magnification)
        }
    } finally {
        if (pinching && !ended) onEnd(magnification, null)
    }
}

/** The picture's outline on a card drawn at the deck's size: cut at the cell's foot. */
private data class MorphOutline(val height: Float, val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, height, CornerRadius(corner)))
}

/**
 * A card between the two layouts. Both its places are fixed; only the share of
 * the way moves, read in the draw phase, so nothing is laid out on the way.
 */
@Composable
internal fun MorphingPageCard(
    tab: OpenTab,
    pages: BrowserPages,
    splitLayout: SplitCardLayout,
    isCurrent: Boolean,
    isFrontCard: Boolean,
    deckFrame: Rect,
    slot: Rect,
    cardSize: Size,
    /** Cards from the deck's focus. */
    offset: Float,
    /** 0 in the app switcher, 1 in the grid. */
    progress: () -> Float,
    reveal: () -> Float,
    modifier: Modifier = Modifier,
) {
    val zen = LocalZenColors.current
    val density = LocalDensity.current
    val surface = MaterialTheme.colorScheme.surface
    val face = tab.face
    val page = face.primary
    val split = face.split
    val session = remember(page.id) { pages.session(page.id) }
    val deckCorner = rememberDeckCardCornerPx()
    val gridCorner = with(density) { GridCardCorner.toPx() }
    val inDeck = showsInDeck(offset)
    val start = if (inDeck) deckFrame else slot
    // Never shorter than the cell will show.
    val boxHeight = max(cardSize.height, cardSize.width * slot.height / max(slot.width, 1f))
    val dim = deckCardDim(offset, zen.isDark)
    LaunchedEffect(tab.shownPages.map { it.id }) {
        for (member in tab.shownPages) pages.session(member.id)?.let(pages::loadShot)
    }

    fun rect(): Rect {
        val t = progress()
        return Rect(
            start.left + (slot.left - start.left) * t,
            start.top + (slot.top - start.top) * t,
            start.right + (slot.right - start.right) * t,
            start.bottom + (slot.bottom - start.bottom) * t,
        )
    }
    fun shown(): Float = reveal() * if (inDeck) 1f else progress().coerceIn(0f, 1f)

    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(with(density) { cardSize.width.toDp() }, with(density) { boxHeight.toDp() })
                .graphicsLayer {
                    val r = rect()
                    val scale = r.width / max(cardSize.width, 1f)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                    translationX = r.left
                    translationY = r.top
                }
                .fadeWithRing(::shown),
        ) {
            // A group's narrower picture fills its card's height in the deck
            // and its cell's width in the grid, and goes from one to the other.
            val handScale = remember(progress) {
                object : ContentScale {
                    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor = lerp(
                        ContentScale.Crop.computeScaleFactor(srcSize, dstSize),
                        ContentScale.FillWidth.computeScaleFactor(srcSize, dstSize),
                        progress().coerceIn(0f, 1f),
                    )
                }
            }
            fun outline(): MorphOutline {
                val r = rect()
                val scale = r.width / max(cardSize.width, 1f)
                val corner = deckCorner + (gridCorner - deckCorner) * progress()
                return MorphOutline(r.height / scale, corner / scale)
            }
            if (tab.group != null) {
                TabGroupFan(
                    tab = tab,
                    pages = pages,
                    splitLayout = splitLayout,
                    corner = deckCorner / density.density,
                    outline = ::outline,
                    foot = { outline().height / max(boxHeight, 1f) },
                    offset = { offset },
                    contentScale = handScale,
                    spread = { progress().coerceIn(0f, 1f) },
                )
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .handWidth(
                        tab, deckCorner / density.density, foot = { outline().height / max(boxHeight, 1f) },
                        spread = { progress().coerceIn(0f, 1f) },
                    )
                    .groupRing(tab.group?.palette?.ring(zen.isDark), ::outline)
                    .graphicsLayer {
                        shape = outline()
                        clip = true
                        val flat = progress().coerceIn(0f, 1f)
                        // A group's front card keeps one on those behind it.
                        val resting = if (tab.group == null) 0.dp else GridHandElevation
                        shadowElevation = 7.dp.toPx() * (1f - flat) + resting.toPx() * flat
                        ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                        spotShadowColor = Color.Black.copy(alpha = 0.3f)
                    }
                    .drawWithContent {
                        drawContent()
                        val grid = progress().coerceIn(0f, 1f)
                        val deck = 1f - grid
                        drawRect(Color.Black, alpha = dim * deck)
                        val shape = outline()
                        fun rim(color: Color, width: Float) {
                            val inset = width / 2f
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - width, shape.height - width),
                                cornerRadius = CornerRadius(max(0f, shape.corner - inset)),
                                style = Stroke(width),
                            )
                        }
                        if (zen.isDark) rim(Color.White.copy(alpha = 0.14f * deck), 0.75.dp.toPx())
                        val unscale = size.width / max(rect().width, 1f)
                        val marked = isCurrent && tab.group?.palette == null
                        rim(
                            zen.ink.copy(alpha = (if (marked) 0.7f else 0.08f) * grid),
                            (if (marked) 2.dp else 0.5.dp).toPx() * unscale,
                        )
                    },
            ) {
                if (split != null) {
                    // Both halves fit the part the card shows at every step,
                    // as they do in the deck and in the cell.
                    Box(
                        Modifier.layout { measurable, constraints ->
                            val height = outline().height.roundToInt().coerceAtLeast(1)
                            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
                        },
                    ) {
                        SplitCardContent(
                            tab = face,
                            pages = pages,
                            split = split,
                            layout = splitLayout,
                            corner = outline().corner / density.density,
                        )
                    }
                } else if (page.isPrivate) {
                    Box(Modifier.fillMaxSize().background(PrivatePageDark))
                    // Its eyes stay in the middle of what the card shows.
                    Box(Modifier.graphicsLayer { translationY = (outline().height - size.height) / 2f }) {
                        PrivatePageCover()
                    }
                } else {
                    OpenPageShot(
                        page = page, session = session, surface = surface,
                        contentScale = if (tab.group == null) ContentScale.FillWidth else handScale,
                    )
                }
            }
            // The names change places: the deck's above the card goes in the
            // first half of the way, the grid's below it comes in the second.
            if (inDeck) {
                Box(
                    Modifier.graphicsLayer {
                        alpha = (1f - progress() * 2.5f).coerceIn(0f, 1f)
                        // The name stands above this box: no buffer to cut it off.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                ) {
                    DeckCardHeader(
                        tab = tab,
                        isFrontCard = isFrontCard,
                        cardWidth = with(density) { cardSize.width.toDp() },
                        offset = { offset },
                        reveal = { 1f },
                    )
                }
            }
        }
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredWidth(with(density) { slot.width.toDp() })
                .graphicsLayer {
                    val r = rect()
                    translationX = r.left
                    translationY = r.bottom + PageGridGeometry.LabelGap.dp.toPx()
                    alpha = reveal() * (progress() * 2f - 1f).coerceIn(0f, 1f)
                    // The shape around a kept tab's icon reaches past this box.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
        ) {
            GridCardLabel(tab)
        }
    }
}

/**
 * Off the deck's edge or under its pile, a card shows in the grid alone and
 * comes and goes in its own cell.
 */
internal fun showsInDeck(offset: Float): Boolean = offset > -4.5f && offset < 2.5f
