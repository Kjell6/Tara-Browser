package de.kjell.zencompanion.ui.screens

import android.os.Build
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import de.kjell.zencompanion.data.SplitPane
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import de.kjell.zencompanion.ui.motion.rememberReducedMotion
import de.kjell.zencompanion.ui.motion.springStiffness
import de.kjell.zencompanion.util.Haptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * One pane as the split stage presents it to a slot. Everything here is in
 * the stage's dp; [contentSize] is the page's stable layout size while the
 * handle is dragged or settling, and null when the page fills its live pane
 * frame.
 */
data class SplitPaneParams(
    val side: SplitPane,
    val active: Boolean,
    val sideBySide: Boolean,
    /** How far this pane has grown into (or out of) the whole page, 0..1. */
    val expansion: Float,
    val contentSize: Size?,
    /** How far a private page's cover has come over it in flight, 0..1. */
    val cover: Float,
)

typealias SplitPaneContent = @Composable (SplitPaneParams) -> Unit

/**
 * The split's controller with Android's haptics wired to the same moments
 * iOS buzzes: a rigid stop on arming, a light one on disarming, the medium
 * tap on a swap double tap and the soft tap when the swap lands.
 */
@Composable
fun rememberSplitController(): SplitController {
    val context = LocalContext.current
    return remember(context) {
        SplitController { kind -> performSplitHaptic(context, kind) }
    }
}

private fun performSplitHaptic(context: android.content.Context, kind: SplitHaptic) {
    when (kind) {
        SplitHaptic.RIGID -> Haptics.perform(context, Haptics.Kind.CONFIRM)
        SplitHaptic.LIGHT -> Haptics.perform(context, Haptics.Kind.SELECTION)
        SplitHaptic.MEDIUM -> Haptics.perform(context, Haptics.Kind.LONG_PRESS)
        SplitHaptic.SOFT -> Haptics.perform(context, Haptics.Kind.SELECTION)
    }
}

/**
 * The live split: two pane slots keyed by page id, the black gap and its
 * handle, an optional picker in the second pane, and the swap flight over
 * them. It fills its parent and knows nothing of the browser.
 *
 * Panes are keyed by [firstId]/[secondId] so that a swap moves each pane's
 * content (a live page view) to its new side without recreating it. While the
 * handle is dragged [SplitPaneParams.contentSize] stays at the page's stable
 * layout size and changes only once on release; the pane itself is clipped to
 * the moving frame.
 *
 * [activePane] is the side of the active page; pass null with a picker or
 * when no side is active. [flight] and [cardLayout] describe the split
 * flying to or from its tab-switcher card. [swapSnapshot]/[swapProgress] are
 * the pictures of Swap; [onSwapSnapshotAppear] starts the leap once they are
 * on screen.
 */
@Composable
fun SplitStage(
    controller: SplitController,
    firstId: Any,
    secondId: Any?,
    modifier: Modifier = Modifier,
    firstTitle: String? = null,
    secondTitle: String? = null,
    activePane: SplitPane? = null,
    morphPane: SplitPane? = null,
    morphProgress: Float = 0f,
    morphTarget: Rect = Rect.Zero,
    morphBackground: Color = Color.Black,
    flight: SplitFlight? = null,
    cardLayout: SplitCardLayout? = null,
    swapSnapshot: SplitSwapSnapshot? = null,
    swapProgress: Float = 0f,
    onSwapSnapshotAppear: () -> Unit = {},
    onPaneTouch: (SplitPane) -> Unit = {},
    onSwap: () -> Unit = {},
    onSeparate: () -> Unit = {},
    onPullShut: (SplitPane) -> Unit = {},
    onRatioCommit: (Float) -> Unit = {},
    onEqualSize: () -> Unit = {},
    first: SplitPaneContent,
    second: SplitPaneContent? = null,
    picker: (@Composable () -> Unit)? = null,
) {
    val density = LocalDensity.current
    val densityValue = density.density
    val reduceMotion = rememberReducedMotion()
    val displayCornerPx = rememberDisplayCornerPx()
    val screenRadius = if (densityValue > 0f) displayCornerPx / densityValue else 0f
    val context = LocalContext.current
    SideEffect {
        controller.installHapticSinkIfAbsent { kind -> performSplitHaptic(context, kind) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screen = Size(maxWidth.value, maxHeight.value)
        val sideBySide = screen.width > screen.height
        val hasSecondPage = secondId != null && second != null

        SideEffect {
            if (controller.size != screen) controller.size = screen
            if (controller.sideBySide != sideBySide) controller.sideBySide = sideBySide
        }

        val geo = SplitGeometry(
            size = screen,
            ratio = controller.shownRatio,
            sideBySide = sideBySide,
            gap = SplitStyle.gap * (1f - controller.closeShut),
            morphPane = morphPane,
            morphProgress = morphProgress,
            morphTarget = morphTarget,
        )
        val flightFrames = if (flight != null && morphPane == null && cardLayout != null) {
            cardLayout.flightFrames(controller.ratio, flight, screenRadius)
        } else {
            null
        }

        val entries = buildList {
            add(SplitPaneEntry(firstId, SplitPane.FIRST, firstTitle, first))
            val secondContent = second
            val secondKey = secondId
            if (secondKey != null && secondContent != null) {
                add(SplitPaneEntry(secondKey, SplitPane.SECOND, secondTitle, secondContent))
            }
        }

        Box(Modifier.fillMaxSize()) {
            if (flightFrames != null && flight != null && cardLayout != null) {
                val visible = flightFrames.frames.visible
                val shape = SplitPaneShape(
                    SplitPaneRadii(
                        topLeading = flightFrames.outer,
                        bottomLeading = flightFrames.outer,
                        bottomTrailing = flightFrames.outer,
                        topTrailing = flightFrames.outer,
                    ),
                )
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                (visible.left * densityValue).roundToInt(),
                                (visible.top * densityValue).roundToInt(),
                            )
                        }
                        .size(visible.width.coerceAtLeast(0f).dp, visible.height.coerceAtLeast(0f).dp)
                        .shadow(
                            elevation = (20f * flight.lift).coerceAtLeast(0f).dp,
                            shape = shape,
                            clip = false,
                        )
                        .background(Color.Black, shape),
                )
            } else {
                Box(Modifier.fillMaxSize().background(Color.Black))
            }
            if (morphPane != null && morphProgress > 0f) {
                val t = morphProgress.coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(morphBackground.copy(alpha = morphBackground.alpha * t)),
                )
            }

            entries.forEach { entry ->
                key(entry.id) {
                    SplitPaneSlot(
                        controller = controller,
                        side = entry.side,
                        title = entry.title,
                        geo = geo,
                        flightFrames = flightFrames,
                        cardLayout = cardLayout,
                        screenRadius = screenRadius,
                        activePane = activePane,
                        hasSecondPage = hasSecondPage,
                        morphPane = morphPane,
                        morphProgress = morphProgress,
                        reduceMotion = reduceMotion,
                        cover = flight?.cover?.toFloat() ?: 0f,
                        onPaneTouch = onPaneTouch,
                        content = entry.content,
                    )
                }
            }

            if (!hasSecondPage && picker != null) {
                SplitPickerPane(
                    geo = geo,
                    screenRadius = screenRadius,
                    content = picker,
                )
            }

            SplitHandle(
                controller = controller,
                geo = geo,
                modifier = Modifier.fillMaxSize(),
                flight = flight,
                cardLayout = cardLayout,
                screenRadius = screenRadius,
                hasSecondPane = hasSecondPage,
                morphPane = morphPane,
                morphProgress = morphProgress,
                reduceMotion = reduceMotion,
                onSwap = onSwap,
                onEqualSize = onEqualSize,
                onSeparate = onSeparate,
                onPullShut = onPullShut,
                onRatioCommit = onRatioCommit,
            )

            if (swapSnapshot != null) {
                SplitSwapFlight(
                    snapshot = swapSnapshot,
                    geo = geo,
                    progress = swapProgress,
                    modifier = Modifier.zIndex(3f),
                    screenRadius = screenRadius,
                    reduceMotion = reduceMotion,
                    onAppear = onSwapSnapshotAppear,
                )
            }
        }
    }
}

private class SplitPaneEntry(
    val id: Any,
    val side: SplitPane,
    val title: String?,
    val content: SplitPaneContent,
)

@Composable
private fun SplitPaneSlot(
    controller: SplitController,
    side: SplitPane,
    title: String?,
    geo: SplitGeometry,
    flightFrames: SplitFlightFrames?,
    cardLayout: SplitCardLayout?,
    screenRadius: Float,
    activePane: SplitPane?,
    hasSecondPage: Boolean,
    morphPane: SplitPane?,
    morphProgress: Float,
    reduceMotion: Boolean,
    cover: Float,
    onPaneTouch: (SplitPane) -> Unit,
    content: SplitPaneContent,
) {
    val density = LocalDensity.current.density
    val resting = geo.paneFrame(side)
    val fit = if (flightFrames != null) {
        flightFrames.frames.paneFit(side, resting, geo.sideBySide)
    } else {
        null
    }
    val frame = fit?.frame ?: resting
    val window = fit?.window
    val morphing = morphPane == side
    val expanding = if (morphing) morphProgress else 0f
    val radii = if (flightFrames != null && cardLayout != null) {
        cardLayout.radii(side, outer = flightFrames.outer, inner = SplitStyle.innerCorner)
    } else {
        SplitStyle.paneRadii(side, geo.sideBySide, screenRadius, expansion = expanding)
    }
    val active = activePane == side && hasSecondPage
    val closingPane = controller.closingPane == side
    val progress = controller.closeProgress
    val armed = controller.armed
    val dim = if (armed) SplitStyle.closeArmedDim else SplitStyle.closeDim * progress
    val blur = if (closingPane) {
        if (armed) SplitStyle.closeArmedBlur else SplitStyle.closeBlur * progress
    } else {
        0f
    }
    val armedAmount by animateFloatAsState(
        targetValue = if (armed) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = springStiffness(0.28))
        },
        label = "splitArmedScale",
    )
    val unarmedScale = if (closingPane) 1f - SplitStyle.closeScale * progress else 1f
    val armedScale = if (closingPane) SplitStyle.closeArmedScale else 1f
    val scale = unarmedScale + (armedScale - unarmedScale) * armedAmount
    val pulled = controller.pullOffset(
        side = side,
        staying = morphPane,
        progress = morphProgress,
    )
    val pullArmedAmount by animateFloatAsState(
        targetValue = if (controller.sideArmed) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = springStiffness(0.28))
        },
        label = "splitSideArmedScale",
    )
    val pulledTarget = 1f - (1f - SplitStyle.sideArmedScale) *
        (if (morphing) (1f - morphProgress).coerceIn(0f, 1f) else 1f)
    val pullScale = 1f + (pulledTarget - 1f) * pullArmedAmount
    val contentSize = if (hasSecondPage) {
        paneContentSize(side, geo, controller, morphPane)
    } else {
        null
    }
    val shape = SplitPaneShape(radii, window)
    val anchorX = if (geo.sideBySide) {
        if (side == SplitPane.FIRST) 1f else 0f
    } else {
        0.5f
    }
    val anchorY = if (geo.sideBySide) {
        0.5f
    } else {
        if (side == SplitPane.FIRST) 1f else 0f
    }
    val hitTestable = morphPane == null || morphing
    val morphState = rememberUpdatedState(morphPane)
    val touchCallback = rememberUpdatedState(onPaneTouch)
    val blurModifier = if (
        !reduceMotion && closingPane && blur > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        Modifier.blur(blur.dp)
    } else {
        Modifier
    }
    val params = SplitPaneParams(
        side = side,
        active = active,
        sideBySide = geo.sideBySide,
        expansion = expanding,
        contentSize = contentSize,
        cover = cover.coerceIn(0f, 1f),
    )

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    ((frame.left + pulled.x) * density).roundToInt(),
                    ((frame.top + pulled.y) * density).roundToInt(),
                )
            }
            .size(frame.width.coerceAtLeast(0f).dp, frame.height.coerceAtLeast(0f).dp)
            .graphicsLayer {
                scaleX = pullScale
                scaleY = pullScale
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(anchorX, anchorY)
            }
            .zIndex(if (morphing) 2f else 0f)
            .semantics {
                if (title != null) contentDescription = title
                if (active) selected = true
                isTraversalGroup = true
            },
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(blurModifier)
                .clip(shape)
                // Passive touch observation: Initial pass, never consumed, so
                // the page underneath still gets the very first touch.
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
                                    morphState.value == null &&
                                    !controller.closing
                                ) {
                                    touchCallback.value(side)
                                }
                            }
                            if (event.changes.none { it.pressed }) fired = false
                        }
                    }
                },
        ) {
            // One call site for both sizes: a second one would build the page's
            // web view anew as a drag begins. Held to the pane's top left, so a
            // page larger than its pane never shifts.
            Box(
                if (contentSize != null) {
                    Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .size(
                            contentSize.width.coerceAtLeast(0f).dp,
                            contentSize.height.coerceAtLeast(0f).dp,
                        )
                } else {
                    Modifier.fillMaxSize()
                },
            ) {
                content(params)
            }
        }

        if (!hitTestable) {
            Box(Modifier.matchParentSize().blockPointerInput())
        }

        if (closingPane) {
            val alpha = dim.coerceIn(0f, 1f)
            if (alpha > 0f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(shape)
                        .background(Color.Black.copy(alpha = alpha)),
                )
            }
        }

        if (
            active &&
            controller.closingPane == null &&
            morphPane == null &&
            flightFrames == null
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val path = buildPanePath(size, radii, window, this)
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

/**
 * The stable page layout size while a handle drag or settle freezes it. In a
 * portrait stack the height grows to the largest pane share so widening one
 * pane reveals content instead of an empty strip; sideways the width stays at
 * the frozen share because changing it would rewrap the document on every
 * frame. Returns dp.
 */
private fun paneContentSize(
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

@Composable
private fun SplitPickerPane(
    geo: SplitGeometry,
    screenRadius: Float,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val frame = geo.paneFrame(SplitPane.SECOND)
    val shape = SplitPaneShape(SplitStyle.paneRadii(SplitPane.SECOND, geo.sideBySide, screenRadius))
    Box(
        Modifier
            .offset {
                IntOffset(
                    (frame.left * density).roundToInt(),
                    (frame.top * density).roundToInt(),
                )
            }
            .size(frame.width.coerceAtLeast(0f).dp, frame.height.coerceAtLeast(0f).dp)
            .clip(shape)
            .semantics { isTraversalGroup = true },
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
        }
    }
}

/** The picker darkens, blurs and shrinks as it is pulled shut, like a page's pane. */
@Composable
internal fun Modifier.splitPickerSqueeze(
    controller: SplitController,
    sideBySide: Boolean,
    reduceMotion: Boolean,
): Modifier {
    val squeezed = controller.closingPane == SplitPane.SECOND
    val armed = squeezed && controller.armed
    val progress = if (squeezed) controller.closeProgress else 0f
    val armedAmount by animateFloatAsState(
        targetValue = if (armed) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else spring(dampingRatio = 0.62f, stiffness = springStiffness(0.28)),
        label = "splitPickerArmed",
    )
    val dim = if (armed) SplitStyle.closeArmedDim else SplitStyle.closeDim * progress
    val blur = if (armed) SplitStyle.closeArmedBlur else SplitStyle.closeBlur * progress
    val unarmedScale = 1f - SplitStyle.closeScale * progress
    return this
        .graphicsLayer {
            val scale = unarmedScale + (SplitStyle.closeArmedScale - unarmedScale) * armedAmount
            scaleX = scale
            scaleY = scale
            transformOrigin = if (sideBySide) TransformOrigin(0f, 0.5f) else TransformOrigin(0.5f, 0f)
        }
        .then(
            if (!reduceMotion && blur > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.blur(blur.dp)
            } else {
                Modifier
            },
        )
        .drawWithContent {
            drawContent()
            if (dim > 0f) drawRect(Color.Black, alpha = dim.coerceIn(0f, 1f))
        }
}

private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        }
    }
}

/**
 * The handle's look and gestures: the capsule in the gap, the 52 dp touch
 * strip, resize or pull-shut drag, double-tap swap (medium haptic), pull
 * apart along the gap, arming haptics, and TalkBack actions for Swap, Equal
 * Size and Separate Tabs. It also consumes [SplitController.pillDrag] from the
 * upper half's pill through the same drag logic.
 *
 * [geo] and [controller.size] are in dp. [flight], [cardLayout] and
 * [screenRadius] describe the split's flight to/from its card.
 */
@Composable
fun SplitHandle(
    controller: SplitController,
    geo: SplitGeometry,
    modifier: Modifier = Modifier,
    flight: SplitFlight? = null,
    cardLayout: SplitCardLayout? = null,
    screenRadius: Float = 0f,
    hasSecondPane: Boolean = true,
    morphPane: SplitPane? = null,
    morphProgress: Float = 0f,
    reduceMotion: Boolean = false,
    onSwap: () -> Unit = {},
    onEqualSize: () -> Unit = {},
    onSeparate: () -> Unit = {},
    onPullShut: (SplitPane) -> Unit = {},
    onRatioCommit: (Float) -> Unit = {},
) {
    val density = LocalDensity.current.density
    val viewConfiguration = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val actions = remember(controller, scope) { SplitHandleActions(controller, scope) }
    SideEffect {
        controller.installHapticSinkIfAbsent { kind -> performSplitHaptic(context, kind) }
        actions.geo = geo
        actions.reduceMotion = reduceMotion
        actions.hasSecond = hasSecondPane
        actions.morphing = morphPane != null
        actions.onSwap = onSwap
        actions.onSeparate = onSeparate
        actions.onPullShut = onPullShut
        actions.onRatioCommit = onRatioCommit
    }

    val flightFrames = if (flight != null && morphPane == null && cardLayout != null) {
        cardLayout.flightFrames(controller.ratio, flight, screenRadius)
    } else {
        null
    }
    val frame = if (flightFrames != null) {
        val first = flightFrames.frames.first
        if (geo.sideBySide) {
            splitRect(first.right, first.top, geo.gap, first.height)
        } else {
            splitRect(first.left, first.bottom, first.width, geo.gap)
        }
    } else {
        geo.handleHitFrame
    }
    val gapFrame = if (flightFrames == null) geo.handleFrame else null
    val dragging = controller.dragging || controller.sidePull != 0f
    val armed = controller.armed || controller.sideArmed
    val dragAmount by animateFloatAsState(
        targetValue = if (dragging) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.8f, stiffness = springStiffness(0.3))
        },
        label = "splitHandleLength",
    )
    val length = SplitStyle.handleRestLength +
        (SplitStyle.handleDragLength - SplitStyle.handleRestLength) * dragAmount
    val width = if (geo.sideBySide) SplitStyle.handleThickness else length
    val height = if (geo.sideBySide) length else SplitStyle.handleThickness
    val fillOpacity = if (armed) 1f else 0.5f + 0.35f * dragAmount
    val flightFactor = if (flight != null) 1f - flight.lift else 1f
    val stateFactor = when {
        controller.closing -> 0f
        morphPane != null -> max(0f, 1f - morphProgress)
        controller.closeShut > 0.01f -> 0f
        else -> 1f
    }
    val opacity = (flightFactor * stateFactor).coerceIn(0f, 1f)
    val enabled = morphPane == null && !controller.closing && flight == null

    val pillDrag = controller.pillDrag
    LaunchedEffect(controller, pillDrag) {
        when (val drag = pillDrag) {
            is SplitPillDrag.Moved -> actions.dragHandle(drag.translation)
            is SplitPillDrag.Ended -> {
                actions.dragHandle(drag.translation)
                actions.releaseHandle()
            }
            SplitPillDrag.Cancelled -> actions.cancelDrag()
            null -> Unit
        }
    }

    // The strip moves along with the finger, so a drag is measured on the
    // screen: in the strip's own coordinates it would chase itself.
    val stripPlace = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun onScreen(local: Offset): Offset =
        stripPlace[0]?.takeIf { it.isAttached }?.localToRoot(local) ?: local

    val gestureModifier = if (enabled) {
        Modifier.onPlaced { stripPlace[0] = it }.pointerInput(enabled, density, viewConfiguration) {
            if (!enabled) return@pointerInput
            var lastTapUp = Long.MIN_VALUE
            var lastTapDown = Offset.Zero
            awaitPointerEventScope {
                while (true) {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Main,
                    )
                    down.consume()
                    val start = onScreen(down.position)
                    var moved = false
                    var up: PointerInputChange? = null
                    var released = false
                    var hadAxis = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                            val point = onScreen(change.position)
                            val mdx = point.x - start.x
                            val mdy = point.y - start.y
                            if (
                                !moved &&
                                hypot(mdx.toDouble(), mdy.toDouble()) > viewConfiguration.touchSlop
                            ) {
                                moved = true
                            }
                            val translation = Size(mdx / density, mdy / density)
                            // With the lift too: the last stretch can come together with it.
                            actions.dragHandle(translation)
                            // The system took the touch away: nothing was let go.
                            if (event.isSystemCancel()) {
                                lastTapUp = Long.MIN_VALUE
                                break
                            }
                            change.consume()
                            if (!change.pressed) {
                                up = change
                                break
                            }
                        }
                        if (up != null) {
                            hadAxis = controller.axis != null
                            released = true
                            actions.releaseHandle()
                        }
                    } finally {
                        if (!released) actions.cancelDrag()
                    }
                    val upChange = up ?: continue
                    if (!moved && !hadAxis) {
                        val upTime = upChange.uptimeMillis
                        val withinTime = lastTapUp != Long.MIN_VALUE &&
                            (upTime - lastTapUp) in 0..viewConfiguration.doubleTapTimeoutMillis
                        val ddx = start.x - lastTapDown.x
                        val ddy = start.y - lastTapDown.y
                        val withinDistance = lastTapUp != Long.MIN_VALUE &&
                            hypot(ddx.toDouble(), ddy.toDouble()) <= viewConfiguration.touchSlop
                        if (withinTime && withinDistance) {
                            lastTapUp = Long.MIN_VALUE
                            actions.doubleTap()
                        } else {
                            lastTapUp = upTime
                            lastTapDown = start
                        }
                    } else if (moved) {
                        lastTapUp = Long.MIN_VALUE
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .offset {
                    IntOffset(
                        (frame.left * density).roundToInt(),
                        (frame.top * density).roundToInt(),
                    )
                }
                .size(frame.width.coerceAtLeast(0f).dp, frame.height.coerceAtLeast(0f).dp)
                .graphicsLayer { alpha = opacity }
                .then(gestureModifier)
                .semantics {
                    contentDescription = SplitViewText.handle
                    role = Role.Button
                    customActions = listOf(
                        CustomAccessibilityAction(SplitViewText.swap) {
                            if (hasSecondPane) onSwap()
                            true
                        },
                        CustomAccessibilityAction(SplitViewText.equalSize) {
                            if (hasSecondPane) onEqualSize()
                            true
                        },
                        CustomAccessibilityAction(SplitViewText.separateTabs) {
                            if (hasSecondPane) onSeparate()
                            true
                        },
                    )
                },
        ) {
            if (gapFrame != null) {
                Box(
                    Modifier
                        .offset {
                            IntOffset(
                                ((gapFrame.left - frame.left) * density).roundToInt(),
                                ((gapFrame.top - frame.top) * density).roundToInt(),
                            )
                        }
                        .size(gapFrame.width.coerceAtLeast(0f).dp, gapFrame.height.coerceAtLeast(0f).dp)
                        .background(Color.Black),
                )
            }
            val shownPull = controller.shownSidePull
            val pullOffsetX = if (geo.sideBySide) 0f else shownPull
            val pullOffsetY = if (geo.sideBySide) shownPull else 0f
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            (pullOffsetX * density).roundToInt(),
                            (pullOffsetY * density).roundToInt(),
                        )
                    }
                    .size(width.coerceAtLeast(0f).dp, height.coerceAtLeast(0f).dp)
                    .background(
                        color = Color.White.copy(alpha = fillOpacity.coerceIn(0f, 1f)),
                        shape = RoundedCornerShape(percent = 50),
                    ),
            )
        }
    }
}

/**
 * The handle's drag, release and settle state machine, ported from iOS
 * `SplitView.handleGesture`/`dragHandle`/`releaseHandle`/`settleHandle`. The
 * pointer translation and all geometry are in dp; [CoroutineScope] drives the
 * snap-back springs.
 */
private class SplitHandleActions(
    private val controller: SplitController,
    private val scope: CoroutineScope,
) {
    var geo: SplitGeometry = SplitGeometry(Size.Zero, 0.5f, false, SplitStyle.gap)
    var reduceMotion: Boolean = false
    var hasSecond: Boolean = true
    var morphing: Boolean = false
    var onSwap: () -> Unit = {}
    var onSeparate: () -> Unit = {}
    var onPullShut: (SplitPane) -> Unit = {}
    var onRatioCommit: (Float) -> Unit = {}
    private var activeSettle: ActiveSettle? = null

    private class ActiveSettle(
        val ratioEpoch: Int?,
        val closingPane: SplitPane?,
    ) {
        var job: Job? = null
    }

    fun dragHandle(translation: Size) {
        if (controller.closing || morphing) return
        val geo = geo
        if (controller.axis == null) {
            val axis = SplitHandleAxis.of(translation, geo.sideBySide) ?: return
            finishActiveSettle()
            controller.axis = if (!hasSecond) SplitHandleAxis.RESIZE else axis
            controller.dragOrigin = SplitHandleAxis.origin(translation)
            if (controller.axis == SplitHandleAxis.RESIZE) controller.beginDrag()
        }
        val dx = translation.width - controller.dragOrigin.width
        val dy = translation.height - controller.dragOrigin.height
        if (controller.axis == SplitHandleAxis.PULL_APART) {
            controller.apply(SplitSidePull.compute(if (geo.sideBySide) dy else dx))
        } else {
            resize(if (geo.sideBySide) dx else dy, geo)
        }
    }

    private fun resize(move: Float, geo: SplitGeometry) {
        val usable = geo.usable
        val raw = controller.dragStartRatio + move / max(usable, 1f)
        // While picking only the picker can be pulled shut: the page stays.
        controller.apply(SplitHandleDrag.compute(if (hasSecond) raw else max(raw, SplitStyle.minRatio), usable))
    }

    fun releaseHandle() {
        if (controller.axis == null || controller.closing) return
        if (controller.sideArmed) {
            controller.axis = null
            // The active page comes back into place and grows into the whole
            // screen while the other leaves it.
            onSeparate()
        } else if (controller.armed && controller.closingPane != null) {
            val side = controller.closingPane!!
            controller.axis = null
            controller.beginClosing()
            // The browser grows the other pane over this one.
            onPullShut(side)
        } else {
            settleHandle()
        }
    }

    fun cancelDrag() {
        if (controller.axis != null) settleHandle()
    }

    fun doubleTap() {
        if (!hasSecond || controller.axis != null) return
        controller.haptic(SplitHaptic.MEDIUM)
        onSwap()
    }

    /** The finger let go without separating anything: back to rest. */
    fun settleHandle() {
        val axis = controller.axis
        controller.axis = null
        if (axis == SplitHandleAxis.PULL_APART) {
            finishActiveSettle()
            val start = controller.shownSidePull
            controller.beginSidePullSettle()
            if (start == 0f) {
                controller.endSidePullSettle()
                return
            }
            val active = ActiveSettle(ratioEpoch = null, closingPane = null)
            activeSettle = active
            val spec = if (reduceMotion) {
                tween<Float>(durationMillis = 150, easing = EaseOut)
            } else {
                spring(dampingRatio = 0.78f, stiffness = springStiffness(0.32))
            }
            active.job = scope.launch {
                try {
                    animate(
                        initialValue = start,
                        targetValue = 0f,
                        animationSpec = spec,
                    ) { value, _ ->
                        if (activeSettle === active) controller.setShownSidePull(value)
                    }
                } finally {
                    if (activeSettle === active) {
                        activeSettle = null
                        controller.endSidePullSettle()
                    }
                }
            }
            return
        }
        if (!controller.dragging) return
        finishActiveSettle()
        val snapped = SplitHandleDrag.snap(controller.ratio)
        // Give the pages their final layout size once, as the finger lifts;
        // the snap then only moves the panes' clipping edges.
        val epoch = controller.freezeContent(snapped)
        val startShown = controller.shownRatio
        val startClosingPane = controller.closingPane
        val startProgress = controller.closeProgress
        controller.beginShownRatioSettle(snapped)
        controller.dragging = false
        controller.armed = false
        if (hasSecond) onRatioCommit(snapped)
        val active = ActiveSettle(ratioEpoch = epoch, closingPane = startClosingPane)
        activeSettle = active
        val spec = if (reduceMotion) {
            tween<Float>(durationMillis = 150, easing = EaseOut)
        } else {
            spring(dampingRatio = 0.82f, stiffness = springStiffness(0.3))
        }
        active.job = scope.launch {
            try {
                animate(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = spec,
                ) { t, _ ->
                    if (activeSettle === active) {
                        controller.setShownRatio(startShown + (snapped - startShown) * t)
                        if (
                            startClosingPane != null &&
                            controller.closingPane == startClosingPane
                        ) {
                            controller.closeProgress =
                                (startProgress * (1f - t)).coerceIn(0f, 1f)
                        }
                    }
                }
            } finally {
                if (activeSettle === active) {
                    activeSettle = null
                    controller.endShownRatioSettle()
                    if (controller.closingPane == startClosingPane) {
                        controller.closingPane = null
                        controller.closeProgress = 0f
                    }
                    controller.armed = false
                    controller.endContentFreeze(epoch)
                }
            }
        }
    }

    /**
     * Ends a settle in progress at its target immediately, before a new drag
     * takes over. Mirrors SwiftUI state being at the target while the
     * presentation layer was still springing.
     */
    private fun finishActiveSettle() {
        val active = activeSettle ?: return
        activeSettle = null
        active.job?.cancel()
        if (active.ratioEpoch != null) {
            controller.endShownRatioSettle()
            if (controller.closingPane == active.closingPane) {
                controller.closingPane = null
                controller.closeProgress = 0f
            }
            controller.armed = false
            controller.endContentFreeze(active.ratioEpoch)
        } else {
            controller.endSidePullSettle()
        }
    }
}

/**
 * Swap on screen: the two page pictures change places over the live pages,
 * which have already done so. Draws over the stage at [progress] 0..1 on one
 * even clock; [SplitSwapLeap] supplies all the easing. Reduce Motion
 * (snapshot.fadesOnly) only fades the pictures out.
 */
@Composable
fun SplitSwapFlight(
    snapshot: SplitSwapSnapshot,
    geo: SplitGeometry,
    progress: Float,
    modifier: Modifier = Modifier,
    screenRadius: Float = 0f,
    reduceMotion: Boolean = false,
    onAppear: () -> Unit = {},
) {
    val density = LocalDensity.current.density
    val currentOnAppear = rememberUpdatedState(onAppear)
    LaunchedEffect(Unit) { currentOnAppear.value() }
    val fadesOnly = snapshot.fadesOnly || reduceMotion
    val leap = SplitSwapLeap(if (fadesOnly) 0f else progress)
    val alpha = if (fadesOnly) {
        1f - progress.coerceIn(0f, 1f)
    } else {
        leap.opacity
    }
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha.coerceIn(0f, 1f) },
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        val handleFrame = geo.handleFrame
        val handleWidth = if (geo.sideBySide) SplitStyle.handleThickness else SplitStyle.handleRestLength
        val handleHeight = if (geo.sideBySide) SplitStyle.handleRestLength else SplitStyle.handleThickness
        val handleScale = leap.handleScale.coerceAtLeast(0f)
        Box(
            Modifier
                .offset {
                    IntOffset(
                        ((handleFrame.center.x - handleWidth / 2f) * density).roundToInt(),
                        ((handleFrame.center.y - handleHeight / 2f) * density).roundToInt(),
                    )
                }
                .size(handleWidth.dp, handleHeight.dp)
                .graphicsLayer {
                    scaleX = handleScale
                    scaleY = handleScale
                }
                .background(
                    color = Color.White.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(percent = 50),
                ),
        )
        val otherSide = if (snapshot.leaper == SplitPane.FIRST) SplitPane.SECOND else SplitPane.FIRST
        SwapPicture(snapshot, otherSide, leap.other, geo, screenRadius)
        SwapPicture(snapshot, snapshot.leaper, leap.leaper, geo, screenRadius)
    }
}

@Composable
private fun SwapPicture(
    snapshot: SplitSwapSnapshot,
    side: SplitPane,
    pose: SplitSwapLeap.Pose,
    geo: SplitGeometry,
    screenRadius: Float,
) {
    val density = LocalDensity.current.density
    val picture = if (side == SplitPane.FIRST) snapshot.first else snapshot.second
    val place = swapPicturePlacement(side, picture, pose, geo, screenRadius)
    val shape = SplitPaneShape(place.radii)
    val width = place.width.coerceAtLeast(0f)
    val height = place.height.coerceAtLeast(0f)
    Box(
        Modifier
            .offset {
                IntOffset(
                    ((place.centerX - width / 2f) * density).roundToInt(),
                    ((place.centerY - height / 2f) * density).roundToInt(),
                )
            }
            .size(width.dp, height.dp)
            .graphicsLayer {
                scaleX = place.scale
                scaleY = place.scale
                if (geo.sideBySide) {
                    rotationY = place.pitchDegrees.toFloat()
                    rotationX = 0f
                } else {
                    rotationX = place.pitchDegrees.toFloat()
                    rotationY = 0f
                }
                rotationZ = place.tiltDegrees.toFloat()
                // iOS uses perspective 0.3; the inverse matches Compose's
                // camera distance scale.
                cameraDistance = 8f / 0.3f
            }
            .then(
                if (place.shadowAlpha > 0.0) {
                    Modifier.shadow(
                        elevation = place.shadowRadius.coerceAtLeast(0f).dp,
                        shape = shape,
                        clip = false,
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .clip(shape),
        ) {
            Box(Modifier.matchParentSize().background(picture.color))
            val image = picture.image
            val imagePlace = place.image
            if (image != null && imagePlace != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (imagePlace.offsetX * density).roundToInt(),
                                (imagePlace.offsetY * density).roundToInt(),
                            )
                        }
                        .size(
                            imagePlace.width.coerceAtLeast(0f).dp,
                            imagePlace.height.coerceAtLeast(0f).dp,
                        ),
                )
            }
            val settled = picture.settled
            val settledPlace = place.settled
            if (settled != null && settledPlace != null) {
                val settledVisible = remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { settledVisible.value = true }
                val settledAlpha by animateFloatAsState(
                    targetValue = if (settledVisible.value) 1f else 0f,
                    animationSpec = tween(durationMillis = 80, easing = EaseOut),
                    label = "swapSettledAlpha",
                )
                Image(
                    bitmap = settled,
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (settledPlace.offsetX * density).roundToInt(),
                                (settledPlace.offsetY * density).roundToInt(),
                            )
                        }
                        .size(
                            settledPlace.width.coerceAtLeast(0f).dp,
                            settledPlace.height.coerceAtLeast(0f).dp,
                        )
                        .graphicsLayer { alpha = settledAlpha },
                )
            }
            val dim = place.dim.toFloat().coerceIn(0f, 1f)
            if (dim > 0f) {
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = dim)))
            }
        }
    }
}

/**
 * Runs one Swap flight's progress on the right clock and feedback:
 * 0.44 s linear for the leap with a soft tap at touchdown, or with Reduce
 * Motion (`snapshot.fadesOnly`) a 0.2 s ease-out fade and no tap. [onProgress]
 * receives 0..1; the caller renders [SplitSwapFlight] with it and clears the
 * snapshot when this returns.
 */
suspend fun animateSplitSwapFlight(
    snapshot: SplitSwapSnapshot,
    onProgress: (Float) -> Unit,
    onTouchdown: () -> Unit = {},
    reduceMotion: Boolean = false,
) = coroutineScope {
    val fadesOnly = snapshot.fadesOnly || reduceMotion
    val spec = if (fadesOnly) {
        tween<Float>(
            durationMillis = (SplitSwapLeap.fadeDuration * 1000.0).roundToInt(),
            easing = EaseOut,
        )
    } else {
        tween<Float>(
            durationMillis = (SplitSwapLeap.duration * 1000.0).roundToInt(),
            easing = LinearEasing,
        )
    }
    val touchdown = if (fadesOnly) {
        null
    } else {
        launch {
            delay((SplitSwapLeap.duration * SplitSwapLeap.landing * 1000.0).roundToLong())
            onTouchdown()
        }
    }
    try {
        animate(initialValue = 0f, targetValue = 1f, animationSpec = spec) { value, _ ->
            onProgress(value)
        }
    } finally {
        touchdown?.cancel()
    }
}

/** A pane's outline from its four dp radii, optionally clipped to a window. */
internal class SplitPaneShape(
    private val radii: SplitPaneRadii,
    private val window: Rect? = null,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ) = androidx.compose.ui.graphics.Outline.Generic(
        buildPanePath(size, radii, window, density),
    )
}

/**
 * Builds the pane's path in pixels from dp radii; [window] is in dp relative
 * to the pane's own top-left. Compose has no continuous corner style, so the
 * corners are circular arcs at the exact radii (the same everywhere else in
 * the app).
 */
internal fun buildPanePath(
    size: Size,
    radii: SplitPaneRadii,
    window: Rect?,
    density: Density,
): Path {
    val path = Path()
    val left: Float
    val top: Float
    val right: Float
    val bottom: Float
    if (window != null) {
        val d = density.density
        left = window.left * d
        top = window.top * d
        right = window.right * d
        bottom = window.bottom * d
    } else {
        left = 0f
        top = 0f
        right = size.width
        bottom = size.height
    }
    val w = right - left
    val h = bottom - top
    if (w <= 0f || h <= 0f) return path
    val limit = kotlin.math.min(w, h) / 2f
    val d = density.density
    fun corner(r: Float): CornerRadius =
        CornerRadius((r * d).coerceIn(0f, limit))
    val round = RoundRect(
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        topLeftCornerRadius = corner(radii.topLeading),
        topRightCornerRadius = corner(radii.topTrailing),
        bottomRightCornerRadius = corner(radii.bottomTrailing),
        bottomLeftCornerRadius = corner(radii.bottomLeading),
    )
    path.addRoundRect(round)
    return path
}
