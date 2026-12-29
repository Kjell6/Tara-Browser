package de.kjell.zencompanion.ui.screens

import android.view.ViewTreeObserver
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kjell.zencompanion.R
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.SplitPane
import de.kjell.zencompanion.ui.browser.BarGlow
import de.kjell.zencompanion.ui.browser.BarGlowLook
import de.kjell.zencompanion.ui.browser.BarGlowSampler
import de.kjell.zencompanion.ui.browser.BrowserPages
import de.kjell.zencompanion.ui.browser.PageSession
import de.kjell.zencompanion.ui.browser.splitBarGround
import de.kjell.zencompanion.ui.components.Favicon
import de.kjell.zencompanion.ui.theme.LocalZenColors
import de.kjell.zencompanion.ui.theme.chrome
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * State of the split UI while a split (or its picker) is on screen. The store
 * owns the split itself; this holds only what the animation, the bars and the
 * picker need across recompositions, as iOS `MiniBrowserView`'s split state.
 */
@Stable
class SplitUiState(val controller: SplitController) {
    /** The pane growing into (or out of) the whole page while entering/leaving. */
    var morphPane by mutableStateOf<SplitPane?>(null)
    var morphProgress by mutableFloatStateOf(0f)
    var morphEpoch = 0

    /** The [morphEpoch] in which the picker makes way for its page. */
    var pickerClosingEpoch = -1

    /** The [morphEpoch] in which the page grows whole for a pull from the picker. */
    var pickerPullEpoch = -1

    /** Swap pictures over the live pages, and how far the leap has run. */
    var swapSnapshot by mutableStateOf<SplitSwapSnapshot?>(null)
    var swapSlide by mutableFloatStateOf(0f)
    var swapEpoch = 0

    /** Which of the two split bar slots is the active half (0 first, 1 second). */
    var frontBarSlot by mutableIntStateOf(0)

    /** The picker's search uses the first page's address editor for the split. */
    var searchingForSplit by mutableStateOf(false)

    /** A gesture on the bar owns the release, not a tap on the address. */
    var barGesture by mutableStateOf(false)
}

@Composable
internal fun rememberSplitUiState(): SplitUiState {
    val controller = rememberSplitController()
    return remember(controller) { SplitUiState(controller) }
}

/** Insets and bar clearances for the split panes, all in dp. */
data class SplitLayoutInsets(
    val top: Float,
    val left: Float,
    val right: Float,
    val navigation: Float,
    /** The single-page bottom clearance (what the ordinary bar reserves). */
    val singleClearance: Float,
    /** What an open bar takes from a single page beyond the folded one: now, and at most. */
    val barHidden: Float = 0f,
    val barTravel: Float = 0f,
)

/** Bottom gap metrics of the split bars, in dp (ported from iOS metrics). */
internal const val SplitPillHeightDp = 24f
internal const val SplitPillGapDp = 6f
internal const val SplitActiveBarHeightDp = 44f
internal const val SplitActiveBarGapDp = 12f

/**
 * Air under the small pill: against the screen edge it sits just above the
 * gesture bar, otherwise 6 dp above the gap (iOS `splitMinimizedGapPadding`).
 */
internal fun splitPillBottomGap(touchesBottom: Boolean, navigationInset: Float): Float =
    if (!touchesBottom) {
        SplitPillGapDp
    } else {
        max(10f, navigationInset - 17f)
    }

/**
 * Air under the active split bar: its tailored bottom gap where the pane
 * touches the screen edge, and a small margin above the gap otherwise.
 */
internal fun splitActiveBottomGap(touchesBottom: Boolean, navigationInset: Float): Float =
    if (!touchesBottom) {
        SplitActiveBarGapDp
    } else {
        max(8f, navigationInset - 14f).coerceAtLeast(10f)
    }

/**
 * Height a split pane's page keeps clear at its foot for its bar: the full
 * one-row bar, or the small pill (iOS `splitPageClearance`).
 */
internal fun splitPageClearance(
    touchesBottom: Boolean,
    minimized: Boolean,
    navigationInset: Float,
): Float = if (minimized) {
    splitPillBottomGap(touchesBottom, navigationInset) + SplitPillHeightDp
} else {
    splitActiveBottomGap(touchesBottom, navigationInset) + SplitActiveBarHeightDp
}

/** The stable page layout size (dp) while the handle is dragged or settling. */
internal fun splitPaneContentSize(
    side: SplitPane,
    geo: SplitGeometry,
    controller: SplitController,
    morphPane: SplitPane?,
): Size? {
    val ratio = controller.contentRatio ?: return null
    if (morphPane != null || controller.closing) return null
    if (geo.sideBySide) {
        val frozen = SplitGeometry(
            size = geo.size,
            ratio = ratio,
            sideBySide = true,
            gap = geo.gap,
        )
        return frozen.paneFrame(side).size
    }
    val height = if (controller.dragging) {
        geo.usable * (1f - SplitStyle.minRatio)
    } else {
        val settled = SplitGeometry(
            size = geo.size,
            ratio = ratio,
            sideBySide = false,
            gap = geo.gap,
        )
        settled.paneFrame(side).height
    }
    return Size(geo.size.width, height)
}

/**
 * Where a pane's bar sits sideways: inside the side safe-area strips, the way
 * iOS trims the split chrome's frame (iOS `splitChromeLayout`).
 */
internal fun splitChromeFrame(
    geo: SplitGeometry,
    side: SplitPane,
    sideBySide: Boolean,
    leftInset: Float,
    rightInset: Float,
): Rect {
    val frame = geo.paneFrame(side)
    if (!sideBySide) return frame
    return if (side == SplitPane.FIRST) {
        val leading = max(frame.left, leftInset)
        Rect(leading, frame.top, frame.right, frame.bottom)
    } else {
        val trailing = min(frame.right, geo.size.width - rightInset)
        Rect(frame.left, frame.top, trailing, frame.bottom)
    }
}

/**
 * The small 24 dp address pill of a split's bar: the active bar folded away,
 * or the resting half's address. A tap opens/activates, a drag from the upper
 * half's pill feeds [SplitPillDrag] to the handle (measured on the screen, since
 * the pill moves with its pane).
 */
@Composable
internal fun SplitPill(
    label: String,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onDrag: ((SplitPillDrag) -> Unit)? = null,
    enabled: Boolean = true,
    reduceMotion: Boolean = false,
) {
    val zen = LocalZenColors.current
    val pressed = remember { mutableStateOf(false) }
    val pressScale by animateFloatAsState(
        targetValue = if (pressed.value) 1.1f else 1f,
        animationSpec = tween(if (reduceMotion) 0 else 110),
        label = "splitPillPress",
    )
    val gesture = splitPillGesture(label, onTap, onDrag, enabled, pressed)

    Box(
        modifier
            .then(gesture)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .height(SplitPillHeightDp.dp)
            .widthIn(max = 220.dp)
            .clip(RoundedCornerShape(50))
            // See-through, like the panes of the ordinary bar: the page's
            // colour in the ground beneath shows through.
            .background(BarGlowLook.pane(zen.isDark)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = zen.ink,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
    }
}

/**
 * The split pill's touch: a short tap calls [onTap], a drag past 10 dp feeds
 * [onDrag] (measured on the screen, since the pill moves with its pane), and
 * [pressed] is true while a finger rests on it.
 */
@Composable
internal fun splitPillGesture(
    label: String,
    onTap: () -> Unit,
    onDrag: ((SplitPillDrag) -> Unit)?,
    enabled: Boolean,
    pressed: MutableState<Boolean>,
): Modifier {
    val density = LocalDensity.current.density
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tapState = rememberUpdatedState(onTap)
    val dragState = rememberUpdatedState(onDrag)
    val enabledState = rememberUpdatedState(enabled)
    fun rootPoint(local: Offset): Offset =
        place[0]?.takeIf { it.isAttached }?.localToRoot(local) ?: local

    return if (enabled) {
        Modifier
            .onPlaced { place[0] = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed.value = true
                    val startRoot = rootPoint(down.position)
                    val startedAt = down.uptimeMillis
                    var dragging = false
                    var movedFar = false
                    var done = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            // The system took the touch away: nothing was let go.
                            if (event.isSystemCancel()) break
                            val here = rootPoint(change.position)
                            val dx = (here.x - startRoot.x) / density
                            val dy = (here.y - startRoot.y) / density
                            val distance = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                            // The bar's swipe took the finger: no tap any more.
                            if (change.isConsumed) {
                                movedFar = true
                                pressed.value = false
                            }
                            if (!dragging && distance >= 10f && dragState.value != null) {
                                dragging = true
                                pressed.value = false
                            }
                            if (!dragging && distance >= 24f) {
                                movedFar = true
                                pressed.value = false
                            }
                            if (!change.pressed) {
                                change.consume()
                                if (dragging) {
                                    dragState.value?.invoke(SplitPillDrag.Ended(Size(dx, dy)))
                                } else if (!movedFar && change.uptimeMillis - startedAt <= 550) {
                                    if (enabledState.value) tapState.value()
                                }
                                done = true
                                break
                            }
                            if (dragging) {
                                dragState.value?.invoke(SplitPillDrag.Moved(Size(dx, dy)))
                            }
                            change.consume()
                        }
                    } finally {
                        pressed.value = false
                        if (!done && dragging) {
                            dragState.value?.invoke(SplitPillDrag.Cancelled)
                        }
                    }
                }
            }
            .semantics {
                contentDescription = label
                role = Role.Button
                // The gesture above is touch only: TalkBack and switches tap here.
                onClick {
                    if (enabledState.value) tapState.value()
                    true
                }
            }
    } else {
        Modifier
    }
}

/**
 * The resting half's small pill over the split stage: positioned against its
 * pane's foot, moving with the pane while the tabs are pulled apart, fading in
 * over 0.3 s after the split lands and hidden while its pane's chrome is out of
 * the way.
 */
@Composable
internal fun SplitRestingPillOverlay(
    controller: SplitController,
    side: SplitPane,
    restingSession: PageSession,
    splitInsets: SplitLayoutInsets,
    visible: Boolean,
    /** A locked private half: its address stays to itself. */
    locked: Boolean,
    reduceMotion: Boolean,
    onActivate: () -> Unit,
    onPillDrag: ((SplitPillDrag) -> Unit)?,
) {
    // Keyed: as the halves trade places the collector would show the other
    // page's address for one more frame.
    val state = androidx.compose.runtime.key(restingSession.id) {
        restingSession.viewModel.state.collectAsState().value
    }
    val url = state.currentUrl.ifEmpty { restingSession.startUrl.ifEmpty { state.failedUrl } }
    val label = if (locked) {
        androidx.compose.ui.res.stringResource(R.string.kept_private_tab)
    } else if (url.isEmpty()) {
        androidx.compose.ui.res.stringResource(R.string.browser_search_placeholder)
    } else {
        addressDisplay(url)
    }
    var everShown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) everShown = true }
    val alpha by animateFloatAsState(
        targetValue = if (visible && everShown) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (visible && everShown) 300 else 120,
            easing = androidx.compose.animation.core.EaseOut,
        ),
        label = "splitRestingPill",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current.density
        val screen = Size(maxWidth.value, maxHeight.value)
        val sideBySide = screen.width > screen.height
        val geo = SplitGeometry(
            size = screen,
            ratio = controller.shownRatio,
            sideBySide = sideBySide,
            gap = SplitStyle.gap * (1f - controller.closeShut),
            morphPane = null,
            morphProgress = 0f,
        )
        val frame = splitChromeFrame(geo, side, sideBySide, splitInsets.left, splitInsets.right)
        val pulled = controller.pullOffset(side, staying = null, progress = 0f)
        val touchesBottom = frame.bottom >= screen.height - 1f
        val bottomInset = screen.height - frame.bottom +
            splitPillBottomGap(touchesBottom, splitInsets.navigation)
        val centerOffset = (frame.left + frame.width / 2f) - screen.width / 2f + pulled.x
        SplitPill(
            label = label,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset.dp)
                .offset {
                    IntOffset(
                        (centerOffset * density).roundToInt(),
                        (pulled.y * density).roundToInt(),
                    )
                }
                .graphicsLayer { this.alpha = alpha },
            onTap = onActivate,
            onDrag = onPillDrag,
            enabled = visible,
            reduceMotion = reduceMotion,
        )
    }
}

/**
 * A minimal placeholder for the second pane's picker until the full
 * [SplitPagePicker] lands: other open pages as rows, a search field opening
 * the browser's own address editor, and a close control. Calls the same
 * callbacks the real picker uses (`onPickPage(id)`, `onSearch`, `onCancel`).
 */
@Composable
internal fun SplitPickerPlaceholder(
    pages: BrowserPages,
    excluding: String,
    openPages: List<OpenPage>,
    onPickPage: (String) -> Unit,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
) {
    val zen = LocalZenColors.current
    val choices = remember(openPages, excluding) {
        openPages.filter { it.id != excluding && it.url.isNotEmpty() }.sortedByDescending { it.lastUsedAt }
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(zen.background)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = SplitViewText.splitView,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = zen.ink,
            )
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = androidx.compose.ui.res.stringResource(R.string.common_cancel),
                    tint = zen.ink,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(zen.chrome, RoundedCornerShape(22.dp))
                .clickable(onClick = onSearch)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = zen.ink.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = SplitViewText.searchPlaceholder,
                style = MaterialTheme.typography.bodyMedium,
                color = zen.ink.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            choices.forEach { page ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPickPage(page.id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Favicon(urlString = page.url, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = page.title.ifEmpty { page.url },
                            style = MaterialTheme.typography.bodyMedium,
                            color = zen.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = page.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = zen.ink.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The ground under a split pane's bar or resting pill, tinted by its own page:
 * each pane has a cast and a sampler of its own, reading the rows right above
 * this ground (see [BarGlow]). A private page's pixels are never read.
 */
@Composable
internal fun SplitPaneGround(
    pageId: String,
    isPrivate: Boolean,
    reads: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    val hostView = LocalView.current
    val context = LocalContext.current
    val glow = remember(pageId) { BarGlow() }
    val sampler = remember(pageId) { BarGlowSampler(glow) }
    val rowsPx = with(LocalDensity.current) { 3.dp.roundToPx() }
    LaunchedEffect(glow) { glow.run { withFrameNanos { it } } }
    DisposableEffect(hostView, sampler) {
        sampler.window = context.activity()?.window
        val listener = ViewTreeObserver.OnDrawListener { sampler.poke() }
        val observer = hostView.viewTreeObserver
        observer.addOnDrawListener(listener)
        onDispose {
            if (observer.isAlive) observer.removeOnDrawListener(listener)
            sampler.dispose()
        }
    }
    LaunchedEffect(sampler, reads, isPrivate) {
        sampler.enabled = reads && !isPrivate
        if (isPrivate) glow.set(null)
    }
    Box(
        modifier
            .onGloballyPositioned {
                val b = it.boundsInWindow()
                sampler.setGround(b.left, b.top, b.right, rowsPx)
            }
            .splitBarGround(glow, dark),
    )
}
