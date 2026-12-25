package de.kjell.zencompanion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.BuildConfig
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.data.OpenTabGroup
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.theme.LocalZenColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * How the cards behind a group's front one lie: as a hand, or straight behind
 * it with only their top edges showing. A test build can switch between them,
 * to compare; every other build has the hand. Port of iOS `TabGroupLook`.
 */
internal object TabGroupLook {
    private val chosen = mutableStateOf(false)
    var isStack: Boolean
        get() = BuildConfig.TEST_LABEL.isNotEmpty() && chosen.value
        set(value) { chosen.value = value }
}

/**
 * How a group's cards are held, like a hand of cards: they turn about the
 * middle of the bottom edge, so the foot of the card stays calm and the hand
 * opens at the top. Port of iOS `TabGroupFan`.
 */
internal object TabGroupHand {
    /** How many cards a group shows, the front one included. */
    const val Shown = 3
    /** Degrees from one card to the next. */
    private const val Turn = -3f
    /** What each card further back loses of its size. */
    private const val Shrink = 0.025f
    private const val StackShrink = 0.05f
    /** How far each card of the stack shows over the next, as a share of its height. */
    private const val StackRise = 0.014f
    /** Two layers of a hand are as far apart in the dark as this share of a step in the deck. */
    const val Depth = 0.5f

    /** Beside the focus a hand closes a little, so it keeps to its own place. */
    fun spread(offset: Float): Float = 1f - 0.5f * min(1f, abs(offset))
    fun angle(behind: Int, spread: Float): Float = if (TabGroupLook.isStack) 0f else Turn * behind * spread
    fun scale(behind: Int): Float = 1f - (if (TabGroupLook.isStack) StackShrink else Shrink) * behind

    /**
     * What a card is scaled and turned about, [foot] being where the card
     * ends as a share of its box. For the stack a point above it, so the
     * smaller card comes out over the edge of the one before it.
     */
    fun origin(foot: Float = 1f): TransformOrigin =
        TransformOrigin(0.5f, if (TabGroupLook.isStack) -foot * StackRise / StackShrink else foot)

    /** How far a group's cards show over the top of its front one, as a share of its height. */
    fun rise(tab: OpenTab): Float =
        if (TabGroupLook.isStack) StackRise * (min(Shown, tab.members.size) - 1).coerceAtLeast(0) else 0f

    /** How many cards lie on this one. Those further back than a hand shows lie under its last one. */
    fun behind(index: Int, count: Int): Int = min(Shown - 1, count - 1 - index)
}

/** The pages whose pictures a card shows. A big group shows only its front ones. */
internal val OpenTab.shownPages: List<OpenPage>
    get() = if (group == null) pages else members.takeLast(TabGroupHand.Shown).flatMap { it.pages }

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
    spread: () -> Float = { 1f },
    contentScale: ContentScale = ContentScale.FillWidth,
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
                    .graphicsLayer {
                        transformOrigin = TabGroupHand.origin(foot())
                        rotationZ = TabGroupHand.angle(behind, spread())
                        scaleX = TabGroupHand.scale(behind)
                        scaleY = TabGroupHand.scale(behind)
                        shape = outline()
                        clip = true
                        shadowElevation = 7.dp.toPx()
                        ambientShadowColor = Color.Black.copy(alpha = 0.3f)
                        spotShadowColor = Color.Black.copy(alpha = 0.3f)
                    }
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
                    SplitCardContent(
                        tab = member,
                        pages = pages,
                        split = split,
                        layout = splitLayout,
                        corner = corner,
                        loadsPictures = false,
                    )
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
) {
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
    val onRename: (OpenTab) -> Unit,
    val onUngroup: (OpenTab) -> Unit,
) {
    companion object {
        val None = TabGroupActions(emptyList(), {}, { _, _ -> }, {}, {}, {})
    }
}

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
                        }
                        .graphicsLayer {
                            transformOrigin = TabGroupHand.origin()
                            rotationZ = TabGroupHand.angle(behind, TabGroupHand.spread(handOffset)) * (1f - progress())
                            val scale = between(TabGroupHand.scale(behind), 1f)
                            scaleX = scale
                            scaleY = scale
                        },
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
                    rise = height * TabGroupHand.rise(card),
                    offset = { handOffset },
                    reveal = { (1f - 2f * progress()).coerceIn(0f, 1f) },
                )
            }
        }
    }
}

/** Above the deck, inside a group: the way back out of it, and its name. */
@Composable
internal fun TabGroupBar(name: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val zen = LocalZenColors.current
    Box(modifier.fillMaxWidth().height(DockSide)) {
        Text(
            text = name,
            color = zen.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.Center)
                // Clear of the back button, and of the gear across from it.
                .padding(horizontal = DockSide + 12.dp)
                .semantics { heading() },
        )
        DockButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            description = stringResource(R.string.browser_back),
            tint = zen.ink,
            onClick = onBack,
            modifier = Modifier.align(Alignment.CenterStart),
        )
    }
}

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
