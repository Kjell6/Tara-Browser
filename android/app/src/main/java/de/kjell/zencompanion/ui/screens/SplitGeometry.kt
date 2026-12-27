package de.kjell.zencompanion.ui.screens

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.SplitPane
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The split view's few new user-facing texts, in one place until approved.
 * Port of iOS `SplitViewText`.
 */
object SplitViewText {
    const val splitView = "Split View"
    const val searchPlaceholder = "Search…"
    const val swap = "Swap"
    const val equalSize = "Equal Size"
    const val separateTabs = "Separate Tabs"
    const val openInSplitView = "Open in Split View"
    const val handle = "Split handle"
}

/**
 * The split's measurements and motion values, kept apart from the views.
 * Port of iOS `SplitStyle`.
 *
 * Every measurement here is in dp (the Android equivalent of SwiftUI points).
 * The pure geometry below works in those same dp numbers; the Compose layer
 * converts pixels to dp at its edges and back to pixels when drawing.
 */
object SplitStyle {
    /** Black between the two pages. */
    const val gap = 14f
    /** Where the two pages meet, before scaling to a card. */
    const val innerCorner = 36f
    /** The handle's pill while resting and under a finger. */
    const val handleThickness = 5f
    const val handleRestLength = 40f
    const val handleDragLength = 56f
    /**
     * How far the handle's touch target reaches across the split line, into
     * both pages, and along the screen's full span. 52 dp leaves a touch
     * starting 15 dp beyond the 14 dp gap comfortably inside the target.
     */
    const val handleHitSpan = 52f
    /** Past this share the squeezed pane resists and counts towards closing. */
    const val minRatio = 0.2f
    /** Finger travel (dp) past the smallest size that arms the pull shut. */
    const val closeTravel = 60f
    /**
     * What pulling a pane shut does: separate the two tabs, or close the
     * squeezed one. Kept as a constant so the policy can be switched in one
     * place.
     */
    const val pullShutCloses = false
    /**
     * Finger travel (dp) before a touch on the handle counts as a drag, and
     * how much more it must run along the gap than across it to pull the tabs
     * apart instead of resizing them.
     */
    const val dragSlop = 6f
    const val sideDominance = 1.3f
    /** Finger travel (dp) along the gap that arms separating the tabs. */
    const val sideTravel = 70f
    const val sideArmedScale = 0.96f
    /** Only this share of extra travel moves the handle, up to the cap. */
    const val overshootGive = 0.25f
    const val overshootCap = 40f
    /** Where the handle settles on release when close enough. */
    val snapStops: List<Float> = listOf(1f / 3f, 0.5f, 2f / 3f)
    const val snapDistance = 0.05f
    /** The active pane's outline. */
    const val outlineWidth = 1.5f
    const val outlineOpacity = 0.22f
    /** How the squeezed pane darkens, blurs and shrinks. */
    const val closeDim = 0.4f
    const val closeArmedDim = 0.62f
    const val closeBlur = 4f
    const val closeArmedBlur = 10f
    const val closeScale = 0.04f
    const val closeArmedScale = 0.9f
    /** The corner a grid card has. */
    const val cardOuterCorner = 16f

    /**
     * The panes' corners in a split: the display's where a pane meets the
     * screen edge, [innerCorner] where the two panes meet. A pane growing into
     * the whole screen gives all four corners up to square.
     *
     * [screenRadius] is the display's corner radius in dp (iOS reads
     * `DisplayCorners.radius`). [expansion] is clamped to 0..1.
     */
    fun paneRadii(
        side: SplitPane,
        sideBySide: Boolean,
        screenRadius: Float,
        expansion: Float = 0f,
    ): SplitPaneRadii {
        val screen = screenRadius
        val inner = innerCorner
        val base = when {
            side == SplitPane.FIRST && !sideBySide -> SplitPaneRadii(
                topLeading = screen,
                bottomLeading = inner,
                bottomTrailing = inner,
                topTrailing = screen,
            )
            side == SplitPane.SECOND && !sideBySide -> SplitPaneRadii(
                topLeading = inner,
                bottomLeading = screen,
                bottomTrailing = screen,
                topTrailing = inner,
            )
            side == SplitPane.FIRST && sideBySide -> SplitPaneRadii(
                topLeading = screen,
                bottomLeading = screen,
                bottomTrailing = inner,
                topTrailing = inner,
            )
            else -> SplitPaneRadii(
                topLeading = inner,
                bottomLeading = inner,
                bottomTrailing = screen,
                topTrailing = screen,
            )
        }
        val t = expansion.coerceIn(0f, 1f)
        if (t <= 0f) return base
        return SplitPaneRadii(
            topLeading = base.topLeading * (1f - t),
            bottomLeading = base.bottomLeading * (1f - t),
            bottomTrailing = base.bottomTrailing * (1f - t),
            topTrailing = base.topTrailing * (1f - t),
        )
    }
}

/** A pane's four corners, interpolated on its way into the whole screen (dp). */
data class SplitPaneRadii(
    val topLeading: Float = 0f,
    val bottomLeading: Float = 0f,
    val bottomTrailing: Float = 0f,
    val topTrailing: Float = 0f,
) {
    fun mixedWith(other: SplitPaneRadii, t: Float): SplitPaneRadii = SplitPaneRadii(
        topLeading = topLeading + (other.topLeading - topLeading) * t,
        bottomLeading = bottomLeading + (other.bottomLeading - bottomLeading) * t,
        bottomTrailing = bottomTrailing + (other.bottomTrailing - bottomTrailing) * t,
        topTrailing = topTrailing + (other.topTrailing - topTrailing) * t,
    )
}

/** One step of the handle's drag, as plain numbers (ratio is unitless). */
data class SplitHandleDrag(
    val ratio: Float,
    val closingPane: SplitPane?,
    val closeProgress: Float,
    val armed: Boolean,
) {
    companion object {
        /**
         * Between the smallest shares the handle follows the finger. Past them
         * the squeezed pane resists, and the pull counts towards closing it.
         *
         * [usable] is the span available to the panes in dp; [rawRatio] is the
         * finger's ratio without limits. Returns the resisted ratio.
         */
        fun compute(rawRatio: Float, usable: Float): SplitHandleDrag {
            if (usable <= 0f) {
                return SplitHandleDrag(
                    ratio = rawRatio.coerceIn(SplitStyle.minRatio, 1f - SplitStyle.minRatio),
                    closingPane = null,
                    closeProgress = 0f,
                    armed = false,
                )
            }
            val minR = SplitStyle.minRatio
            val maxR = 1f - minR
            val side: SplitPane?
            val overshoot: Float
            if (rawRatio < minR) {
                side = SplitPane.FIRST
                overshoot = (minR - rawRatio) * usable
            } else if (rawRatio > maxR) {
                side = SplitPane.SECOND
                overshoot = (rawRatio - maxR) * usable
            } else {
                side = null
                overshoot = 0f
            }
            val give = min(overshoot * SplitStyle.overshootGive, SplitStyle.overshootCap) / usable
            val ratio = when (side) {
                SplitPane.FIRST -> minR - give
                SplitPane.SECOND -> maxR + give
                null -> rawRatio
            }
            val progress = min(overshoot / SplitStyle.closeTravel, 1f)
            return SplitHandleDrag(
                ratio = ratio,
                closingPane = side,
                closeProgress = progress,
                armed = progress >= 1f,
            )
        }

        /**
         * Clamps to the pane's shares and lands on a third, a half or two
         * thirds when the handle is close enough.
         */
        fun snap(ratio: Float): Float {
            val clamped = ratio.coerceIn(SplitStyle.minRatio, 1f - SplitStyle.minRatio)
            val nearest = SplitStyle.snapStops.minByOrNull { abs(it - clamped) } ?: clamped
            return if (abs(nearest - clamped) < SplitStyle.snapDistance) nearest else clamped
        }
    }
}

/** Which way a drag on the handle goes, settled once it leaves the slop. */
enum class SplitHandleAxis {
    /** Across the gap, from pane to pane: resizes. */
    RESIZE,

    /** Along the gap: pulls the two tabs apart. */
    PULL_APART;

    companion object {
        /**
         * Nil while the finger has not moved far enough to tell.
         * [translation] is the finger's travel in dp.
         */
        fun of(translation: Size, sideBySide: Boolean): SplitHandleAxis? {
            val reach = hypot(translation.width.toDouble(), translation.height.toDouble())
            if (reach < SplitStyle.dragSlop) return null
            val across = abs(if (sideBySide) translation.width else translation.height)
            val along = abs(if (sideBySide) translation.height else translation.width)
            return if (along > across * SplitStyle.sideDominance) PULL_APART else RESIZE
        }

        /**
         * Where the drag takes hold: the point its slop was used up. The first
         * step to get here can be long, a quick flick or a frame that came late,
         * and the handle follows all of it.
         */
        fun origin(translation: Size): Size {
            val reach = hypot(translation.width.toDouble(), translation.height.toDouble()).toFloat()
            if (reach <= SplitStyle.dragSlop) return translation
            val share = SplitStyle.dragSlop / reach
            return Size(translation.width * share, translation.height * share)
        }
    }
}

/** One step of pulling the two tabs apart along the gap (distances in dp). */
data class SplitSidePull(
    /**
     * How far the handle goes with the finger. Each pane moves half of it,
     * the first with the finger and the second against it.
     */
    val distance: Float,
    val armed: Boolean,
) {
    companion object {
        /** [travel] is the finger's travel along the gap in dp. */
        fun compute(travel: Float): SplitSidePull {
            val reach = abs(travel)
            val extra = max(0f, reach - SplitStyle.sideTravel)
            val give = min(extra * SplitStyle.overshootGive, SplitStyle.overshootCap)
            val distance = min(reach, SplitStyle.sideTravel) + give
            return SplitSidePull(
                distance = if (travel < 0f) -distance else distance,
                armed = reach >= SplitStyle.sideTravel,
            )
        }
    }
}

/**
 * The split's geometry at one moment: where the two panes, the gap and the
 * handle sit in the screen's own coordinates. All values are in dp (size,
 * gap, result rectangles); ratio is unitless.
 */
data class SplitGeometry(
    val size: Size,
    val ratio: Float,
    val sideBySide: Boolean,
    val gap: Float,
    /** The pane on its way into (or out of) the whole screen, and how far. */
    val morphPane: SplitPane? = null,
    val morphProgress: Float = 0f,
    /** Where a pane sits when it is the whole page (dp). */
    val morphTarget: Rect = Rect.Zero,
) {
    val usable: Float get() = max(0f, (if (sideBySide) size.width else size.height) - gap)
    val firstLength: Float get() = usable * ratio.coerceIn(0f, 1f)
    val secondLength: Float get() = max(0f, usable - firstLength)

    private fun splitFrame(side: SplitPane): Rect = if (sideBySide) {
        if (side == SplitPane.FIRST) {
            splitRect(0f, 0f, firstLength, size.height)
        } else {
            splitRect(firstLength + gap, 0f, secondLength, size.height)
        }
    } else {
        if (side == SplitPane.FIRST) {
            splitRect(0f, 0f, size.width, firstLength)
        } else {
            splitRect(0f, firstLength + gap, size.width, secondLength)
        }
    }

    fun paneFrame(side: SplitPane): Rect {
        val base = splitFrame(side)
        val target = morphPane
        if (target == null || side != target || morphTarget.width <= 0f || morphProgress <= 0f) {
            return base
        }
        val t = morphProgress.coerceIn(0f, 1f)
        return splitRect(
            x = base.left + (morphTarget.left - base.left) * t,
            y = base.top + (morphTarget.top - base.top) * t,
            width = base.width + (morphTarget.width - base.width) * t,
            height = base.height + (morphTarget.height - base.height) * t,
        )
    }

    /** The gap between the two pages (dp). */
    val handleFrame: Rect
        get() = if (sideBySide) {
            splitRect(firstLength, 0f, gap, size.height)
        } else {
            splitRect(0f, firstLength, size.width, gap)
        }

    /**
     * The handle's touch target: at least 52 dp across the split line and the
     * full span of the screen, reaching a little way into both pages.
     */
    val handleHitFrame: Rect
        get() {
            val span = max(gap, SplitStyle.handleHitSpan)
            if (sideBySide) {
                val center = firstLength + gap / 2f
                return splitRect(center - span / 2f, 0f, span, size.height)
            }
            val center = firstLength + gap / 2f
            return splitRect(0f, center - span / 2f, size.width, span)
        }

    /** [point] in dp; nil in the gap or outside the split. */
    fun pane(point: Offset): SplitPane? {
        if (paneFrame(SplitPane.FIRST).containsPoint(point)) return SplitPane.FIRST
        if (paneFrame(SplitPane.SECOND).containsPoint(point)) return SplitPane.SECOND
        return null
    }
}

/**
 * A drag on the address pill beside the gap, handed on to the handle. The
 * translation in [Moved] is the finger's travel from where it came down, in dp.
 */
sealed interface SplitPillDrag {
    data class Moved(val translation: Size) : SplitPillDrag

    /** Lifted there: the last stretch can come together with the lift. */
    data class Ended(val translation: Size) : SplitPillDrag
    data object Cancelled : SplitPillDrag
}

/** A haptic feedback the split asks for by the iOS generator it mirrors. */
enum class SplitHaptic { RIGID, LIGHT, MEDIUM, SOFT }

/**
 * The split's live state, shared by the panes, the handle and the browser's
 * chrome placement. One controller lives in the browser view. Port of iOS
 * `SplitController`, with Compose state for every value the UI reads.
 */
@Stable
class SplitController(
    onHaptic: ((SplitHaptic) -> Unit)? = null,
) {
    private var hapticSink: ((SplitHaptic) -> Unit)? = onHaptic

    /** Wires Android feedback when the creator did not provide its own sink. */
    internal fun installHapticSinkIfAbsent(sink: (SplitHaptic) -> Unit) {
        if (hapticSink == null) hapticSink = sink
    }

    /** A drag under way on the upper half's pill; the handle follows it. */
    var pillDrag by mutableStateOf<SplitPillDrag?>(null)

    private val ratioState = mutableFloatStateOf(0.5f)

    /**
     * The handle's current place. During a drag this includes the resisted
     * overshoot; otherwise it is the split's saved ratio. Setting it from
     * outside moves the visual split too, unless a settle animation in this
     * controller is still interpolating towards it.
     */
    var ratio: Float
        get() = ratioState.floatValue
        set(value) {
            ratioState.floatValue = value
            if (!ratioAnimating) shownRatioState.floatValue = value
        }

    /** The ratio the split is drawn at while a release settles on [ratio]. */
    internal val shownRatio: Float get() = shownRatioState.floatValue
    private val shownRatioState = mutableFloatStateOf(0.5f)
    private var ratioAnimating = false

    var dragging by mutableStateOf(false)
    var dragStartRatio by mutableFloatStateOf(0.5f)
    var closingPane by mutableStateOf<SplitPane?>(null)
    var closeProgress by mutableFloatStateOf(0f)
    var armed by mutableStateOf(false)
    /** The release has gone past arming: the squeezed pane slides shut. */
    var closing by mutableStateOf(false)
    var closeShut by mutableFloatStateOf(0f)

    /** What the drag in progress does; null until the finger leaves the slop. */
    var axis: SplitHandleAxis? = null

    /** Where the finger was when the axis was settled, so nothing jumps (dp). */
    var dragOrigin: Size = Size.Zero

    /** The handle's way along the gap while the tabs are pulled apart (dp). */
    private val sidePullState = mutableFloatStateOf(0f)
    var sidePull: Float
        get() = sidePullState.floatValue
        private set(value) {
            sidePullState.floatValue = value
        }

    /** The pull distance being drawn while a cancelled pull settles back (dp). */
    internal val shownSidePull: Float get() = shownSidePullState.floatValue
    private val shownSidePullState = mutableFloatStateOf(0f)
    private var sidePullAnimating = false

    var sideArmed by mutableStateOf(false)
        private set

    /** Full-screen size the split covers, in dp. */
    var size: Size by mutableStateOf(Size.Zero)
    var sideBySide by mutableStateOf(false)

    /**
     * The ratio the pages keep their layout size at while the handle is
     * dragged or settling. Null when the pages fill their live pane frames.
     */
    var contentRatio: Float? by mutableStateOf(null)
        private set
    private var contentEpoch = 0

    fun reset(ratio: Float) {
        ratioAnimating = false
        this.ratio = ratio
        dragging = false
        dragStartRatio = ratio
        closingPane = null
        closeProgress = 0f
        armed = false
        closing = false
        closeShut = 0f
        axis = null
        endSidePull()
        contentEpoch += 1
        contentRatio = null
    }

    fun beginDrag() {
        ratioAnimating = false
        shownRatioState.floatValue = ratio
        dragStartRatio = ratio
        dragging = true
        closingPane = null
        closeProgress = 0f
        armed = false
        closing = false
        closeShut = 0f
        contentEpoch += 1
        contentRatio = dragStartRatio
    }

    /**
     * Keeps the pages laid out at this ratio while the split settles onto it.
     * Returns the epoch to hand back to [endContentFreeze].
     */
    fun freezeContent(ratio: Float): Int {
        contentEpoch += 1
        contentRatio = ratio
        return contentEpoch
    }

    /** Ends the freeze only if no newer drag or freeze has started since. */
    fun endContentFreeze(epoch: Int) {
        if (contentEpoch == epoch) contentRatio = null
    }

    fun apply(state: SplitHandleDrag) {
        ratioAnimating = false
        ratio = state.ratio
        closingPane = state.closingPane
        closeProgress = state.closeProgress
        val wasArmed = armed
        armed = state.armed
        if (armed != wasArmed) {
            hapticSink?.invoke(if (armed) SplitHaptic.RIGID else SplitHaptic.LIGHT)
        }
    }

    fun apply(pull: SplitSidePull) {
        sidePullAnimating = false
        sidePull = pull.distance
        shownSidePullState.floatValue = pull.distance
        if (sideArmed != pull.armed) {
            sideArmed = pull.armed
            hapticSink?.invoke(if (sideArmed) SplitHaptic.RIGID else SplitHaptic.LIGHT)
        }
    }

    fun endSidePull() {
        sidePullAnimating = false
        sidePull = 0f
        shownSidePullState.floatValue = 0f
        sideArmed = false
    }

    /** Starts a pull settling to rest without a buzz; the handle animates the rest. */
    internal fun beginSidePullSettle() {
        sidePullAnimating = true
        sidePull = 0f
        sideArmed = false
    }

    internal fun setShownSidePull(value: Float) {
        if (sidePullAnimating) shownSidePullState.floatValue = value
    }

    internal fun endSidePullSettle() {
        sidePullAnimating = false
        sidePull = 0f
        shownSidePullState.floatValue = 0f
        sideArmed = false
    }

    /** Starts a ratio settle whose model value is already the target. */
    internal fun beginShownRatioSettle(target: Float) {
        ratioAnimating = true
        ratio = target
    }

    internal fun setShownRatio(value: Float) {
        if (ratioAnimating) shownRatioState.floatValue = value
    }

    internal fun endShownRatioSettle() {
        ratioAnimating = false
        shownRatioState.floatValue = ratioState.floatValue
    }

    internal fun snapShownRatioToModel() {
        ratioAnimating = false
        shownRatioState.floatValue = ratioState.floatValue
    }

    fun haptic(kind: SplitHaptic) {
        hapticSink?.invoke(kind)
    }

    /**
     * How far a pane has moved along the gap (dp). While the tabs separate,
     * the pane that stays comes back into place and the other leaves the
     * screen.
     */
    fun pullOffset(side: SplitPane, staying: SplitPane?, progress: Float): Offset {
        val distance = shownSidePull
        if (distance == 0f) return Offset.Zero
        val pulled = (if (side == SplitPane.FIRST) distance else -distance) / 2f
        val offset: Float
        if (staying != null && side != staying) {
            val span = if (sideBySide) size.height else size.width
            offset = pulled + ((if (pulled < 0f) -span else span) - pulled) * progress
        } else {
            offset = pulled * (1f - (if (staying == null) 0f else progress))
        }
        return if (sideBySide) Offset(0f, offset) else Offset(offset, 0f)
    }

    fun beginClosing() {
        if (closingPane == null) return
        closing = true
        dragging = false
        contentEpoch += 1
        contentRatio = null
        // Keep closingPane so its dim and blur stay through the slide.
    }

    fun finishClosing() {
        closing = false
        dragging = false
        closingPane = null
        closeProgress = 0f
        armed = false
        closeShut = 0f
        endSidePull()
        ratioAnimating = false
        shownRatioState.floatValue = ratioState.floatValue
        contentEpoch += 1
        contentRatio = null
    }

    /** The split's geometry at the current (possibly settling) ratio, in dp. */
    val geometry: SplitGeometry
        get() {
            val gap = SplitStyle.gap * (1f - closeShut)
            return SplitGeometry(
                size = size,
                ratio = shownRatio,
                sideBySide = sideBySide,
                gap = gap,
            )
        }
}

/** One page as it looked just before Swap. Units are dp for the rectangles. */
data class SplitSwapPicture(
    var image: ImageBitmap? = null,
    /**
     * The page in its new pane, taking over in flight: another height can lay
     * a page out anew, and that must not show after the landing.
     */
    var settled: ImageBitmap? = null,
    /** The page's own color, for where the picture does not reach. */
    var color: Color = Color.Black,
    /** Where its web view was on screen, and where it is after the swap. */
    var from: Rect = Rect.Zero,
    var to: Rect = Rect.Zero,
    /**
     * How far a swap moved the page's content inside its web view, in dp: a
     * page at its top starts below the status bar only in the upper pane.
     */
    var shift: Float = 0f,
)

/**
 * Both pages just before Swap, by the pane each one leaves. The pictures fly;
 * the live pages change places unseen underneath.
 */
data class SplitSwapSnapshot(
    /** The pictures belong to this split and show over no other page. */
    val splitId: String,
    var first: SplitSwapPicture,
    var second: SplitSwapPicture,
    /** The pane whose page leaps over the other one. */
    var leaper: SplitPane,
    /** Reduce Motion: the old pictures only fade out where they are. */
    var fadesOnly: Boolean = false,
)

/**
 * Swap's choreography at one moment, `t` running evenly from 0 to 1: the
 * leaping page ducks, jumps over the other one and lands with a bounce,
 * while the other one shrinks back and slides through underneath.
 */
class SplitSwapLeap(time: Float) {
    data class Pose(
        /** The way from the old pane to the new one, 0 to 1. */
        val travel: Float = 0f,
        /** Landing bounce along the travel, as a share of the screen. */
        val bounce: Float = 0f,
        /** The arc out to the side, 0 to 1. */
        val arc: Float = 0f,
        val scale: Float = 1f,
        /** Degrees in the screen's plane and into its depth. */
        val tilt: Double = 0.0,
        val pitch: Double = 0.0,
        val dim: Double = 0.0,
    )

    val leaper: Pose
    val other: Pose
    val handleScale: Float
    /** The pictures give way to the live pages once everything is at rest. */
    val opacity: Float

    init {
        val t = time.coerceIn(0f, 1f).toDouble()
        fun smooth(x: Double): Double {
            val c = x.coerceIn(0.0, 1.0)
            return c * c * (3.0 - 2.0 * c)
        }
        fun bump(from: Double, to: Double): Double =
            if (t <= from || t >= to) 0.0 else sin(PI * (t - from) / (to - from))

        val run = ((t - 0.05) / 0.55).coerceIn(0.0, 1.0)
        val air = bump(0.05, 0.62)
        val since = t - landing
        val land = if (since > 0.0) exp(-since * 12.0) * sin(since * 22.0) else 0.0
        val behind = bump(0.0, 0.64)
        leaper = Pose(
            travel = smooth(run).toFloat(),
            bounce = (land * 0.016).toFloat(),
            arc = air.toFloat(),
            scale = (1.0 - 0.05 * bump(0.0, 0.14) + 0.07 * air - 0.05 * land).toFloat(),
            tilt = 5.0 * air,
            pitch = 13.0 * sin(run * PI * 2.0),
        )
        other = Pose(
            travel = smooth((t - 0.03) / 0.55).toFloat(),
            bounce = (land * 0.012).toFloat(),
            scale = (1.0 - 0.2 * behind - 0.03 * land).toFloat(),
            dim = 0.5 * behind,
        )
        handleScale = max(0.0, (1.0 - 1.6 * air) * (1.0 + 0.35 * land)).toFloat()
        opacity = (1.0 - smooth((t - 0.86) / 0.14)).toFloat()
    }

    companion object {
        /** Seconds. */
        const val duration = 0.44
        /** When the page touches down, as a share of [duration]. */
        const val landing = 0.57
        /** Reduce Motion: the old pictures only fade, for this many seconds. */
        const val fadeDuration = 0.2
    }
}

/**
 * The split between the whole screen and its card, in the screen's own dp.
 * One calculation for the live pages in flight and for the card's picture, so
 * the two lie exactly on each other where one takes over.
 */
data class SplitCardLayout(
    /** The whole screen, safe areas included: what the split covers (dp). */
    val screen: Size,
    /** The strips a page keeps out of and a card does not show (dp). */
    var top: Float,
    var leading: Float,
    var trailing: Float,
) {
    val sideBySide: Boolean get() = screen.width > screen.height

    /** The part of the screen a card is a picture of. */
    val page: Rect
        get() = splitRect(
            x = leading,
            y = top,
            width = max(1f, screen.width - leading - trailing),
            height = max(1f, screen.height - top),
        )

    /**
     * The same layout for a card narrower than the page, as in a group's hand:
     * both halves give up width, so the split still fills the card's height
     * and none of it is cut off.
     */
    fun narrowedTo(cardSize: Size): SplitCardLayout {
        val strips = leading + trailing
        // Never so narrow that the halves would change places.
        val least = if (sideBySide) screen.height + 1f - strips else 1f
        val width = max(least, page.height * cardSize.width / max(cardSize.height, 1f))
        return if (width < page.width) copy(screen = Size(width + strips, screen.height)) else this
    }

    data class Frames(
        var visible: Rect,
        var first: Rect,
        var second: Rect,
    )

    /**
     * `lift` 0 is the whole screen, 1 the card, which leaves the safe-area
     * strips out. `cut` (dp) is what a grid cell takes off the bottom: both
     * halves give up the same share, so the second one never vanishes.
     */
    fun frames(ratio: Float, lift: Float, cut: Float = 0f): Frames {
        val gap = SplitStyle.gap
        val x = leading * lift
        val y = top * lift
        val maxX = screen.width - trailing * lift
        val maxY = max(y, screen.height - cut)
        val visible = splitRect(x, y, max(0f, maxX - x), max(0f, maxY - y))
        if (sideBySide) {
            val middle = (screen.width - gap) * ratio
            return Frames(
                visible = visible,
                first = splitRect(x, y, max(0f, middle - x), visible.height),
                second = splitRect(
                    middle + gap,
                    y,
                    max(0f, maxX - middle - gap),
                    visible.height,
                ),
            )
        }
        val whole = max(1f, page.height - gap)
        val share = max(0f, whole - cut) / whole
        val middle = top + max(0f, (screen.height - gap) * ratio - top) * share
        return Frames(
            visible = visible,
            first = splitRect(x, y, visible.width, max(0f, middle - y)),
            second = splitRect(
                x,
                middle + gap,
                visible.width,
                max(0f, maxY - middle - gap),
            ),
        )
    }

    /**
     * The outer corners meet the display on screen and the card's own curve
     * once lifted; the inner ones stay.
     */
    fun radii(side: SplitPane, outer: Float, inner: Float): SplitPaneRadii =
        if (side == SplitPane.FIRST && !sideBySide) {
            SplitPaneRadii(
                topLeading = outer,
                bottomLeading = inner,
                bottomTrailing = inner,
                topTrailing = outer,
            )
        } else if (side == SplitPane.SECOND && !sideBySide) {
            SplitPaneRadii(
                topLeading = inner,
                bottomLeading = outer,
                bottomTrailing = outer,
                topTrailing = inner,
            )
        } else if (side == SplitPane.FIRST) {
            SplitPaneRadii(
                topLeading = outer,
                bottomLeading = outer,
                bottomTrailing = inner,
                topTrailing = inner,
            )
        } else {
            SplitPaneRadii(
                topLeading = inner,
                bottomLeading = inner,
                bottomTrailing = outer,
                topTrailing = outer,
            )
        }
}

/** The live split's pose on its way to its card in the tab switcher. */
data class SplitFlight(
    /** 0 is the whole screen, 1 the card. */
    var lift: Float,
    /** What a grid cell cuts off the bottom, in screen dp. */
    var cut: Float,
    /** The card's corner, in screen dp. */
    var corner: Float,
    /** How far a private page's cover has come over it. */
    var cover: Double,
)

/** Where a pane is in flight: its fixed frame and the window it shows (dp). */
data class SplitPaneFit(
    val frame: Rect,
    val window: Rect?,
)

/** The panes' rectangles and outer corner in flight (screen dp). */
data class SplitFlightFrames(
    val frames: SplitCardLayout.Frames,
    val outer: Float,
)

/**
 * One shared calculation for the live split in flight and the card it lands
 * on. [flight] supplies lift/cut/corner, [ratio] the split's share.
 */
fun SplitCardLayout.flightFrames(
    ratio: Float,
    flight: SplitFlight,
    screenRadius: Float,
): SplitFlightFrames {
    val outer = screenRadius + (flight.corner - screenRadius) * flight.lift.coerceIn(0f, 1f)
    return SplitFlightFrames(
        frames = frames(ratio = ratio, lift = flight.lift, cut = flight.cut),
        outer = outer,
    )
}

/**
 * In flight the panes keep their resting size and only their windows close
 * in. The second pane's content starts where its window does, so it moves
 * along. [resting] is the pane's normal frame from [SplitGeometry.paneFrame].
 */
fun SplitCardLayout.Frames.paneFit(
    side: SplitPane,
    resting: Rect,
    sideBySide: Boolean,
): SplitPaneFit {
    if (side == SplitPane.FIRST) {
        val flown = first
        return SplitPaneFit(
            frame = resting,
            window = splitRect(
                flown.left - resting.left,
                flown.top - resting.top,
                flown.width,
                flown.height,
            ),
        )
    }
    val flown = second
    val frame = splitRect(
        x = if (sideBySide) flown.left else resting.left,
        y = if (sideBySide) resting.top else flown.top,
        width = resting.width,
        height = resting.height,
    )
    return SplitPaneFit(
        frame = frame,
        window = splitRect(
            flown.left - frame.left,
            flown.top - frame.top,
            flown.width,
            flown.height,
        ),
    )
}

/** One page's half of a card, in the card's own dp (origin at the picture's top-left). */
data class SplitCardHalf(
    val frame: Rect,
    val radii: SplitPaneRadii,
    /** Padding kept clear of the status bar/safe areas, in card dp. */
    val top: Float,
    val leading: Float,
    val trailing: Float,
)

/** The split drawn as one tab-switcher card, in its own dp. */
data class SplitCardGeometry(
    val scale: Float,
    val outer: Float,
    val inner: Float,
    val whole: Rect,
    val first: SplitCardHalf,
    val second: SplitCardHalf,
    val handleCenter: Offset,
    val handleWidth: Float,
    val handleHeight: Float,
    val handleOpacity: Float,
)

/**
 * The geometry of a split drawn as one card of [cardSize] (dp), with the
 * card's own [corner] and the display's [screenRadius]. `expansion` 1 is the
 * card grown back to the whole screen, reaching into the safe-area strips.
 * Port of iOS `SplitCardContent`.
 */
fun SplitCardLayout.cardGeometry(
    cardSize: Size,
    ratio: Float,
    corner: Float,
    screenRadius: Float,
    expansion: Float = 0f,
): SplitCardGeometry = narrowedTo(cardSize).fittedCardGeometry(cardSize, ratio, corner, screenRadius, expansion)

private fun SplitCardLayout.fittedCardGeometry(
    cardSize: Size,
    ratio: Float,
    corner: Float,
    screenRadius: Float,
    expansion: Float,
): SplitCardGeometry {
    val pageRect = page
    val scale = if (pageRect.width > 0f) cardSize.width / pageRect.width else 0f
    val grown = expansion.coerceIn(0f, 1f)
    // The card stops above the bar's band, the live split does not: grown, it
    // takes the band in as well, past the card's own bounds.
    val cut = max(0f, pageRect.height - cardSize.height / max(scale, 0.01f)) * (1f - grown)
    val frames = frames(ratio = ratio, lift = 1f - grown, cut = cut)
    val outer = corner + (screenRadius * scale - corner) * grown
    val inner = SplitStyle.innerCorner * scale
    fun place(rect: Rect): Rect = splitRect(
        x = (rect.left - pageRect.left) * scale,
        y = (rect.top - pageRect.top) * scale,
        width = rect.width * scale,
        height = rect.height * scale,
    )
    val whole = place(frames.visible)
    val gapRect = if (sideBySide) {
        splitRect(
            x = frames.first.right,
            y = frames.visible.top,
            width = SplitStyle.gap,
            height = frames.visible.height,
        )
    } else {
        splitRect(
            x = frames.visible.left,
            y = frames.first.bottom,
            width = frames.visible.width,
            height = SplitStyle.gap,
        )
    }
    val handle = place(gapRect)
    val firstFrame = place(frames.first)
    val secondFrame = place(frames.second)
    val sideTop = top * grown * scale
    val first = SplitCardHalf(
        frame = firstFrame,
        radii = radii(SplitPane.FIRST, outer, inner),
        top = sideTop,
        leading = if (sideBySide) leading * grown * scale else 0f,
        trailing = 0f,
    )
    val second = SplitCardHalf(
        frame = secondFrame,
        radii = radii(SplitPane.SECOND, outer, inner),
        top = if (sideBySide) sideTop else 0f,
        leading = 0f,
        trailing = if (sideBySide) trailing * grown * scale else 0f,
    )
    return SplitCardGeometry(
        scale = scale,
        outer = outer,
        inner = inner,
        whole = whole,
        first = first,
        second = second,
        handleCenter = handle.center,
        handleWidth = (if (sideBySide) SplitStyle.handleThickness else SplitStyle.handleRestLength) * scale,
        handleHeight = (if (sideBySide) SplitStyle.handleRestLength else SplitStyle.handleThickness) * scale,
        handleOpacity = 0.5f * grown,
    )
}

/** Where one of a swap's two pictures is drawn, in dp. */
data class SplitImagePlacement(
    val width: Float,
    val height: Float,
    val offsetX: Float,
    val offsetY: Float,
)

/** One picture of the swap flight at one moment, in the screen's dp. */
data class SplitSwapPicturePlacement(
    val width: Float,
    val height: Float,
    val centerX: Float,
    val centerY: Float,
    val radii: SplitPaneRadii,
    val image: SplitImagePlacement?,
    val settled: SplitImagePlacement?,
    val scale: Float,
    val tiltDegrees: Double,
    val pitchDegrees: Double,
    val dim: Double,
    val shadowAlpha: Double,
    val shadowRadius: Float,
    val shadowY: Float,
)

/**
 * One swap picture's place, size and pose at [pose]'s progress, measured
 * from the pane it left to the pane it arrives in. Port of iOS
 * `SplitSwapFlight.picture`.
 */
fun swapPicturePlacement(
    side: SplitPane,
    picture: SplitSwapPicture,
    pose: SplitSwapLeap.Pose,
    geo: SplitGeometry,
    screenRadius: Float,
): SplitSwapPicturePlacement {
    val target = if (side == SplitPane.FIRST) SplitPane.SECOND else SplitPane.FIRST
    val old = geo.paneFrame(side)
    val new = geo.paneFrame(target)
    val t = pose.travel
    fun mix(a: Float, b: Float): Float = a + (b - a) * t
    val width = max(0f, mix(old.width, new.width))
    val height = max(0f, mix(old.height, new.height))
    val radii = SplitStyle.paneRadii(side, geo.sideBySide, screenRadius)
        .mixedWith(SplitStyle.paneRadii(target, geo.sideBySide, screenRadius), t)
    val along = (if (side == SplitPane.FIRST) 1f else -1f) * pose.bounce
    val x = mix(old.center.x, new.center.x) +
        (if (geo.sideBySide) along * geo.size.width else pose.arc * geo.size.width * 0.08f)
    val y = mix(old.center.y, new.center.y) +
        (if (geo.sideBySide) -pose.arc * geo.size.height * 0.09f else along * geo.size.height)
    // The other way round the page leans and pitches the other way.
    val way = (if (side == SplitPane.FIRST) 1.0 else -1.0) * (if (geo.sideBySide) -1.0 else 1.0)
    val image = if (picture.image != null) {
        SplitImagePlacement(
            width = max(0f, mix(picture.from.width, picture.to.width)),
            height = max(
                0f,
                picture.from.height * mix(1f, picture.to.width / max(1f, picture.from.width)),
            ),
            offsetX = mix(picture.from.left - old.left, picture.to.left - new.left),
            offsetY = mix(picture.from.top - old.top, picture.to.top - new.top + picture.shift),
        )
    } else {
        null
    }
    val settled = if (picture.settled != null) {
        SplitImagePlacement(
            width = max(0f, mix(picture.from.width, picture.to.width)),
            height = max(
                0f,
                picture.to.height * mix(picture.from.width / max(1f, picture.to.width), 1f),
            ),
            offsetX = mix(picture.from.left - old.left, picture.to.left - new.left),
            offsetY = picture.to.top - new.top,
        )
    } else {
        null
    }
    return SplitSwapPicturePlacement(
        width = width,
        height = height,
        centerX = x,
        centerY = y,
        radii = radii,
        image = image,
        settled = settled,
        scale = pose.scale,
        tiltDegrees = pose.tilt * way,
        pitchDegrees = -pose.pitch * way,
        dim = pose.dim,
        shadowAlpha = 0.6 * pose.arc,
        shadowRadius = 26f * pose.arc,
        shadowY = 18f * pose.arc,
    )
}

/** A rectangle from its origin and size, iOS `CGRect(x:y:width:height:)` style. */
internal fun splitRect(x: Float, y: Float, width: Float, height: Float): Rect =
    Rect(x, y, x + width, y + height)

/**
 * Where the live split (its page rect [page]) maps onto its tab-switcher
 * [card] through the browser's scaled page layer. All values are pixels of
 * the [screen]: [SplitCardPose.x]/[y] are the layer's translation, [scale]
 * the layer's scale about the screen's bottom centre, [corner] the outer
 * corner radius inside that scaled layer and [cut] how much of the page's
 * bottom (layer pixels) the card cuts away.
 */
data class SplitCardPose(
    val x: Float,
    val y: Float,
    val scale: Float,
    val corner: Float,
    val cut: Float,
)

/**
 * The transform that puts the visible split page rectangle onto its card.
 * Port of the geometry in iOS `cardPose()`/`gridCardPose()` including the
 * side safe-area strips a split's page stands inside: the page layer scales
 * and translates as one, while the split's own flight closes its windows in.
 */
fun splitCardPoseFor(
    screen: Size,
    page: Rect,
    card: Rect,
    cardCorner: Float,
): SplitCardPose {
    val scale = if (page.width > 0f) card.width / page.width else 1f
    val cx = screen.width / 2f
    val x = card.left - cx - (page.left - cx) * scale
    val y = card.top - screen.height - (page.top - screen.height) * scale
    val cut = if (scale > 0f) max(0f, page.height - card.height / scale) else 0f
    val corner = if (scale > 0f) cardCorner / scale else cardCorner
    return SplitCardPose(x = x, y = y, scale = scale, corner = corner, cut = cut)
}

/**
 * Pages that left a split between two store states and are not the active
 * one: they go to the background and need a whole-page picture for their
 * card. Port of iOS's `pages.splits` change check.
 */
fun pagesLeavingSplits(
    old: List<OpenSplit>,
    new: List<OpenSplit>,
    activeId: String?,
): List<String> {
    val oldHalves = old.flatMap { listOf(it.firstId, it.secondId) }
    val newHalves = new.flatMap { listOf(it.firstId, it.secondId) }.toSet()
    return oldHalves.filter { it !in newHalves && it != activeId }
}

private fun Rect.containsPoint(point: Offset): Boolean =
    point.x >= left && point.x < right && point.y >= top && point.y < bottom
