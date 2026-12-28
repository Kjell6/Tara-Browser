package de.kjell.zencompanion

import de.kjell.zencompanion.data.RaisedBarPlace
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import de.kjell.zencompanion.ui.screens.SplitCardLayout
import de.kjell.zencompanion.ui.screens.SplitController
import de.kjell.zencompanion.ui.screens.SplitFlight
import de.kjell.zencompanion.ui.screens.SplitHandleAxis
import de.kjell.zencompanion.ui.screens.SplitHandleDrag
import de.kjell.zencompanion.ui.screens.SplitHaptic
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.SplitPane
import de.kjell.zencompanion.ui.screens.SplitPaneRadii
import de.kjell.zencompanion.ui.screens.SplitPillDrag
import de.kjell.zencompanion.ui.screens.SplitSidePull
import de.kjell.zencompanion.ui.screens.SplitStyle
import de.kjell.zencompanion.ui.screens.SplitSwapLeap
import de.kjell.zencompanion.ui.screens.SplitSwapPicture
import de.kjell.zencompanion.ui.screens.SplitSwapSnapshot
import de.kjell.zencompanion.ui.screens.SplitViewText
import de.kjell.zencompanion.ui.screens.SplitGeometry
import de.kjell.zencompanion.ui.screens.cardGeometry
import de.kjell.zencompanion.ui.screens.flightFrames
import de.kjell.zencompanion.ui.screens.pagesLeavingSplits
import de.kjell.zencompanion.ui.screens.splitCardPoseFor
import de.kjell.zencompanion.ui.screens.paneFit
import de.kjell.zencompanion.ui.screens.swapPicturePlacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The split view's pure maths and state holder, ported from iOS
 * `SplitViewTests.swift` plus geometry, card, picture and edge-case coverage
 * (zero sizes, landscape phones and tablets).
 */
class SplitViewTests {
    private class FakeBitmap(
        override val width: Int = 720,
        override val height: Int = 1305,
    ) : ImageBitmap {
        override val colorSpace = ColorSpaces.Srgb
        override val hasAlpha = true
        override val config = ImageBitmapConfig.Argb8888
        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit

        override fun prepareToDraw() = Unit
    }

    private fun rect(x: Float, y: Float, width: Float, height: Float) =
        Rect(x, y, x + width, y + height)

    private fun assertRect(expected: Rect, actual: Rect, accuracy: Float = 0.001f) {
        assertEquals("left", expected.left, actual.left, accuracy)
        assertEquals("top", expected.top, actual.top, accuracy)
        assertEquals("right", expected.right, actual.right, accuracy)
        assertEquals("bottom", expected.bottom, actual.bottom, accuracy)
    }

    // MARK: - Constants and texts

    @Test
    fun textsAndStyleMatchTheIosValues() {
        assertEquals("Split View", SplitViewText.splitView)
        assertEquals("Search…", SplitViewText.searchPlaceholder)
        assertEquals("Swap", SplitViewText.swap)
        assertEquals("Equal Size", SplitViewText.equalSize)
        assertEquals("Separate Tabs", SplitViewText.separateTabs)
        assertEquals("Open in Split View", SplitViewText.openInSplitView)
        assertEquals("Split handle", SplitViewText.handle)

        assertEquals(14f, SplitStyle.gap, 0f)
        assertEquals(36f, SplitStyle.innerCorner, 0f)
        assertEquals(5f, SplitStyle.handleThickness, 0f)
        assertEquals(40f, SplitStyle.handleRestLength, 0f)
        assertEquals(56f, SplitStyle.handleDragLength, 0f)
        assertEquals(52f, SplitStyle.handleHitSpan, 0f)
        assertEquals(0.2f, SplitStyle.minRatio, 0f)
        assertEquals(60f, SplitStyle.closeTravel, 0f)
        assertFalse(SplitStyle.pullShutCloses)
        assertEquals(6f, SplitStyle.dragSlop, 0f)
        assertEquals(1.3f, SplitStyle.sideDominance, 0f)
        assertEquals(70f, SplitStyle.sideTravel, 0f)
        assertEquals(0.96f, SplitStyle.sideArmedScale, 0f)
        assertEquals(0.25f, SplitStyle.overshootGive, 0f)
        assertEquals(40f, SplitStyle.overshootCap, 0f)
        assertEquals(listOf(1f / 3f, 0.5f, 2f / 3f), SplitStyle.snapStops)
        assertEquals(0.05f, SplitStyle.snapDistance, 0f)
        assertEquals(1.5f, SplitStyle.outlineWidth, 0f)
        assertEquals(0.22f, SplitStyle.outlineOpacity, 0f)
        assertEquals(0.4f, SplitStyle.closeDim, 0f)
        assertEquals(0.62f, SplitStyle.closeArmedDim, 0f)
        assertEquals(4f, SplitStyle.closeBlur, 0f)
        assertEquals(10f, SplitStyle.closeArmedBlur, 0f)
        assertEquals(0.04f, SplitStyle.closeScale, 0f)
        assertEquals(0.9f, SplitStyle.closeArmedScale, 0f)
        assertEquals(16f, SplitStyle.cardOuterCorner, 0f)
        assertEquals(0.44, SplitSwapLeap.duration, 0.0)
        assertEquals(0.57, SplitSwapLeap.landing, 0.0)
        assertEquals(0.2, SplitSwapLeap.fadeDuration, 0.0)
    }

    // MARK: - Pane corner radii

    @Test
    fun paneRadiiUseTheDisplayCornersAtTheScreenEdgeAndInnerCornersAtTheGap() {
        val screen = 40f
        assertEquals(
            SplitPaneRadii(topLeading = screen, bottomLeading = 36f, bottomTrailing = 36f, topTrailing = screen),
            SplitStyle.paneRadii(SplitPane.FIRST, sideBySide = false, screenRadius = screen),
        )
        assertEquals(
            SplitPaneRadii(topLeading = 36f, bottomLeading = screen, bottomTrailing = screen, topTrailing = 36f),
            SplitStyle.paneRadii(SplitPane.SECOND, sideBySide = false, screenRadius = screen),
        )
        assertEquals(
            SplitPaneRadii(topLeading = screen, bottomLeading = screen, bottomTrailing = 36f, topTrailing = 36f),
            SplitStyle.paneRadii(SplitPane.FIRST, sideBySide = true, screenRadius = screen),
        )
        assertEquals(
            SplitPaneRadii(topLeading = 36f, bottomLeading = 36f, bottomTrailing = screen, topTrailing = screen),
            SplitStyle.paneRadii(SplitPane.SECOND, sideBySide = true, screenRadius = screen),
        )
    }

    @Test
    fun paneRadiiSquareOffAsThePaneExpandsAndClampExpansion() {
        val screen = 40f
        val base = SplitStyle.paneRadii(SplitPane.FIRST, sideBySide = false, screenRadius = screen)
        assertEquals(
            base,
            SplitStyle.paneRadii(SplitPane.FIRST, false, screen, expansion = 0f),
        )
        assertEquals(
            base,
            SplitStyle.paneRadii(SplitPane.FIRST, false, screen, expansion = -2f),
        )
        val half = SplitStyle.paneRadii(SplitPane.FIRST, false, screen, expansion = 0.5f)
        assertEquals(SplitPaneRadii(20f, 18f, 18f, 20f), half)
        assertEquals(
            SplitPaneRadii(0f, 0f, 0f, 0f),
            SplitStyle.paneRadii(SplitPane.FIRST, false, screen, expansion = 1f),
        )
        assertEquals(
            SplitPaneRadii(0f, 0f, 0f, 0f),
            SplitStyle.paneRadii(SplitPane.SECOND, true, screen, expansion = 2f),
        )
    }

    @Test
    fun paneRadiiMixLinearly() {
        val a = SplitPaneRadii(40f, 36f, 36f, 40f)
        val b = SplitPaneRadii(36f, 20f, 10f, 0f)
        assertEquals(SplitPaneRadii(38f, 28f, 23f, 20f), a.mixedWith(b, 0.5f))
        assertEquals(b, a.mixedWith(b, 1f))
        assertTrue(SplitGeometry(Size(10f, 10f), 0.5f, false, 14f).size.width == 10f)
    }

    // MARK: - Geometry

    @Test
    fun portraitGeometryStacksTheTwoPanesWithTheGapAndHandle() {
        val geo = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
        )
        assertEquals(786f, geo.usable, 0.001f)
        assertEquals(393f, geo.firstLength, 0.001f)
        assertEquals(393f, geo.secondLength, 0.001f)
        assertRect(rect(0f, 0f, 400f, 393f), geo.paneFrame(SplitPane.FIRST))
        assertRect(rect(0f, 393f, 400f, 14f), geo.handleFrame)
        assertRect(rect(0f, 407f, 400f, 393f), geo.paneFrame(SplitPane.SECOND))
        // The 52 dp strip reaches into both pages and spans the screen.
        assertRect(rect(0f, 374f, 400f, 52f), geo.handleHitFrame)
    }

    @Test
    fun landscapeGeometryPlacesThePanesSideBySide() {
        val geo = SplitGeometry(
            size = Size(800f, 400f),
            ratio = 1f / 3f,
            sideBySide = true,
            gap = 14f,
        )
        assertEquals(786f, geo.usable, 0.001f)
        val first = geo.firstLength
        assertEquals(786f / 3f, first, 0.001f)
        assertEquals(786f * 2f / 3f, geo.secondLength, 0.001f)
        assertRect(rect(0f, 0f, first, 400f), geo.paneFrame(SplitPane.FIRST))
        assertRect(rect(first, 0f, 14f, 400f), geo.handleFrame)
        assertRect(rect(first + 14f, 0f, geo.secondLength, 400f), geo.paneFrame(SplitPane.SECOND))
        val center = first + 7f
        assertRect(rect(center - 26f, 0f, 52f, 400f), geo.handleHitFrame)
    }

    @Test
    fun tabletsKeepTheSameGeometryInBothOrientations() {
        val portrait = SplitGeometry(Size(1024f, 1366f), 0.5f, false, 14f)
        assertEquals(1352f, portrait.usable, 0.001f)
        assertRect(rect(0f, 0f, 1024f, 676f), portrait.paneFrame(SplitPane.FIRST))
        assertRect(rect(0f, 690f, 1024f, 676f), portrait.paneFrame(SplitPane.SECOND))
        val landscape = SplitGeometry(Size(1366f, 1024f), 0.25f, true, 14f)
        assertEquals(1352f, landscape.usable, 0.001f)
        assertRect(rect(0f, 0f, 338f, 1024f), landscape.paneFrame(SplitPane.FIRST))
        assertRect(rect(352f, 0f, 1014f, 1024f), landscape.paneFrame(SplitPane.SECOND))
    }

    @Test
    fun geometryClampsRatiosOutsideZeroAndOne() {
        val low = SplitGeometry(Size(400f, 800f), -1f, false, 14f)
        assertEquals(0f, low.firstLength, 0.001f)
        assertEquals(786f, low.secondLength, 0.001f)
        assertRect(rect(0f, 14f, 400f, 786f), low.paneFrame(SplitPane.SECOND))
        val high = SplitGeometry(Size(400f, 800f), 2f, false, 14f)
        assertEquals(786f, high.firstLength, 0.001f)
        assertEquals(0f, high.secondLength, 0.001f)
    }

    @Test
    fun zeroSizedGeometryProducesNoAreaAndFindsNoPane() {
        val geo = SplitGeometry(Size.Zero, 0.5f, false, 14f)
        assertEquals(0f, geo.usable, 0f)
        assertEquals(0f, geo.firstLength, 0f)
        assertEquals(0f, geo.secondLength, 0f)
        assertEquals(Rect.Zero, geo.paneFrame(SplitPane.FIRST))
        assertEquals(rect(0f, 14f, 0f, 0f), geo.paneFrame(SplitPane.SECOND))
        assertNull(geo.pane(Offset.Zero))
        val landscape = SplitGeometry(Size.Zero, 0.5f, true, 14f)
        assertEquals(0f, landscape.usable, 0f)
        assertNull(landscape.pane(Offset.Zero))
        // The hit strip keeps its 52 dp thickness around the split line.
        assertRect(rect(0f, -19f, 0f, 52f), geo.handleHitFrame)
    }

    @Test
    fun paneAtPointFindsThePaneAndLeavesTheGapAndOutsideEmpty() {
        val portrait = SplitGeometry(Size(400f, 800f), 0.5f, false, 14f)
        assertEquals(SplitPane.FIRST, portrait.pane(Offset(200f, 100f)))
        assertNull(portrait.pane(Offset(200f, 400f)))
        assertEquals(SplitPane.SECOND, portrait.pane(Offset(200f, 500f)))
        // CGRect.contains: minimum edge included, maximum edge excluded.
        assertEquals(SplitPane.FIRST, portrait.pane(Offset(0f, 0f)))
        assertNull(portrait.pane(Offset(0f, 393f)))
        assertEquals(SplitPane.SECOND, portrait.pane(Offset(0f, 407f)))
        assertNull(portrait.pane(Offset(400f, 500f)))
        assertNull(portrait.pane(Offset(200f, 800f)))

        val landscape = SplitGeometry(Size(800f, 400f), 0.5f, true, 14f)
        assertEquals(SplitPane.FIRST, landscape.pane(Offset(100f, 200f)))
        assertNull(landscape.pane(Offset(400f, 200f)))
        assertEquals(SplitPane.SECOND, landscape.pane(Offset(700f, 200f)))
    }

    @Test
    fun morphingPaneInterpolatesToItsTargetAndLeavesTheOtherAlone() {
        val target = rect(0f, 0f, 400f, 800f)
        val half = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
            morphPane = SplitPane.FIRST,
            morphProgress = 0.5f,
            morphTarget = target,
        )
        assertRect(rect(0f, 0f, 400f, 596.5f), half.paneFrame(SplitPane.FIRST))
        assertRect(rect(0f, 407f, 400f, 393f), half.paneFrame(SplitPane.SECOND))

        val full = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
            morphPane = SplitPane.FIRST,
            morphProgress = 1.8f,
            morphTarget = target,
        )
        assertRect(target, full.paneFrame(SplitPane.FIRST))

        val before = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
            morphPane = SplitPane.FIRST,
            morphProgress = 0f,
            morphTarget = target,
        )
        assertRect(rect(0f, 0f, 400f, 393f), before.paneFrame(SplitPane.FIRST))

        val noTarget = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
            morphPane = SplitPane.FIRST,
            morphProgress = 0.5f,
            morphTarget = Rect.Zero,
        )
        assertRect(rect(0f, 0f, 400f, 393f), noTarget.paneFrame(SplitPane.FIRST))
    }

    @Test
    fun secondPaneMorphsToItsTargetWithOffset() {
        val target = rect(0f, 100f, 400f, 700f)
        val geo = SplitGeometry(
            size = Size(400f, 800f),
            ratio = 0.5f,
            sideBySide = false,
            gap = 14f,
            morphPane = SplitPane.SECOND,
            morphProgress = 0.5f,
            morphTarget = target,
        )
        assertRect(rect(0f, 253.5f, 400f, 546.5f), geo.paneFrame(SplitPane.SECOND))
        assertRect(rect(0f, 0f, 400f, 393f), geo.paneFrame(SplitPane.FIRST))
    }

    @Test
    fun morphingInLandscapeInterpolatesBothAxes() {
        val target = rect(200f, 0f, 600f, 400f)
        val geo = SplitGeometry(
            size = Size(800f, 400f),
            ratio = 0.5f,
            sideBySide = true,
            gap = 14f,
            morphPane = SplitPane.SECOND,
            morphProgress = 0.5f,
            morphTarget = target,
        )
        val base = rect(407f, 0f, 393f, 400f)
        assertRect(
            rect((base.left + target.left) / 2f, 0f, (393f + 600f) / 2f, 400f),
            geo.paneFrame(SplitPane.SECOND),
        )
    }

    // MARK: - Handle drag rule

    @Test
    fun handleFollowsTheFingerBetweenTheLimits() {
        val state = SplitHandleDrag.compute(rawRatio = 0.4f, usable = 800f)
        assertEquals(0.4f, state.ratio, 0.0001f)
        assertNull(state.closingPane)
        assertEquals(0f, state.closeProgress, 0.0001f)
        assertFalse(state.armed)
        val atMin = SplitHandleDrag.compute(rawRatio = 0.2f, usable = 800f)
        assertEquals(0.2f, atMin.ratio, 0.0001f)
        assertNull(atMin.closingPane)
        val atMax = SplitHandleDrag.compute(rawRatio = 0.8f, usable = 800f)
        assertEquals(0.8f, atMax.ratio, 0.0001f)
        assertNull(atMax.closingPane)
    }

    @Test
    fun pullingPastTheLimitResistsAndArmsClosing() {
        // Eight hundred points usable, pull 20% of that past the smallest
        // share: the handle gives a quarter of it, bounded by 40 pt.
        val raw = 0.2f - 160f / 800f
        val state = SplitHandleDrag.compute(rawRatio = raw, usable = 800f)
        assertEquals(SplitPane.FIRST, state.closingPane)
        assertEquals(0.2f - 40f / 800f, state.ratio, 0.0001f)
        assertEquals(minOf(1f, 160f / SplitStyle.closeTravel), state.closeProgress, 0.0001f)
        assertTrue(state.armed)

        val before = SplitHandleDrag.compute(rawRatio = 0.2f - 40f / 800f, usable = 800f)
        assertEquals(SplitPane.FIRST, before.closingPane)
        assertEquals(40f / SplitStyle.closeTravel, before.closeProgress, 0.0001f)
        assertFalse(before.armed)

        // The same rule mirrored past the largest share.
        val high = SplitHandleDrag.compute(rawRatio = 0.8f + 100f / 800f, usable = 800f)
        assertEquals(SplitPane.SECOND, high.closingPane)
        assertEquals(0.8f + 25f / 800f, high.ratio, 0.0001f)
        assertEquals(1f, high.closeProgress, 0.0001f)
        assertTrue(high.armed)
    }

    @Test
    fun oversizedPullCapsTheGiveAndProgress() {
        val state = SplitHandleDrag.compute(rawRatio = -4f, usable = 800f)
        assertEquals(SplitPane.FIRST, state.closingPane)
        assertEquals(0.2f - 40f / 800f, state.ratio, 0.0001f)
        assertEquals(1f, state.closeProgress, 0f)
        assertTrue(state.armed)
    }

    @Test
    fun dragWithZeroUsableSpanClampsWithoutClosing() {
        val state = SplitHandleDrag.compute(rawRatio = 0.01f, usable = 0f)
        assertEquals(0.2f, state.ratio, 0f)
        assertNull(state.closingPane)
        assertEquals(0f, state.closeProgress, 0f)
        assertFalse(state.armed)
        val high = SplitHandleDrag.compute(rawRatio = 2f, usable = -5f)
        assertEquals(0.8f, high.ratio, 0f)
        assertFalse(high.armed)
    }

    @Test
    fun handleSnapsToThirdsAndHalvesWhenClose() {
        assertEquals(1f / 3f, SplitHandleDrag.snap(0.34f), 0.0001f)
        assertEquals(0.5f, SplitHandleDrag.snap(0.52f), 0.0001f)
        assertEquals(2f / 3f, SplitHandleDrag.snap(0.65f), 0.0001f)
        assertEquals(0.42f, SplitHandleDrag.snap(0.42f), 0.0001f)
        assertEquals(0.2f, SplitHandleDrag.snap(0.05f), 0.0001f)
        assertEquals(0.8f, SplitHandleDrag.snap(0.95f), 0.0001f)
        // Strictly within 0.05 of a stop.
        assertEquals(0.5f, SplitHandleDrag.snap(0.5f + 0.049f), 0.0001f)
        assertEquals(0.5f + 0.05f, SplitHandleDrag.snap(0.5f + 0.05f), 0.0001f)
        assertEquals(0.2f, SplitHandleDrag.snap(0f), 0.0001f)
        assertEquals(0.8f, SplitHandleDrag.snap(1f), 0.0001f)
    }

    // MARK: - Axis and side pull

    @Test
    fun dragOnTheHandlePicksResizeOrPullingApart() {
        assertNull(SplitHandleAxis.of(Size(3f, 3f), sideBySide = false))
        assertEquals(SplitHandleAxis.RESIZE, SplitHandleAxis.of(Size(1f, 8f), sideBySide = false))
        assertEquals(SplitHandleAxis.PULL_APART, SplitHandleAxis.of(Size(-9f, 2f), sideBySide = false))
        // One long first step moves the handle, less the slop alone.
        assertEquals(SplitStyle.dragSlop, SplitHandleAxis.origin(Size(0f, 60f)).height, 0.001f)
        assertEquals(-SplitStyle.dragSlop, SplitHandleAxis.origin(Size(-60f, 0f)).width, 0.001f)
        assertEquals(
            "A slanted drag resizes",
            SplitHandleAxis.RESIZE,
            SplitHandleAxis.of(Size(8f, 8f), sideBySide = false),
        )
        assertEquals(SplitHandleAxis.RESIZE, SplitHandleAxis.of(Size(9f, 2f), sideBySide = true))
        assertEquals(SplitHandleAxis.PULL_APART, SplitHandleAxis.of(Size(2f, 9f), sideBySide = true))
        // Exactly at the 6 dp slop it is already decided.
        assertEquals(SplitHandleAxis.PULL_APART, SplitHandleAxis.of(Size(6f, 0f), sideBySide = false))
        assertEquals(SplitHandleAxis.PULL_APART, SplitHandleAxis.of(Size(0f, -6f), sideBySide = true))
        // Dominance boundary: 1.3 times across, not 1.25.
        assertEquals(SplitHandleAxis.PULL_APART, SplitHandleAxis.of(Size(6f, 2f), sideBySide = false))
        assertEquals(SplitHandleAxis.RESIZE, SplitHandleAxis.of(Size(5f, 4f), sideBySide = false))
        assertNull(SplitHandleAxis.of(Size.Zero, sideBySide = true))
    }

    @Test
    fun pullingApartFollowsTheFingerThenResistsOnceArmed() {
        assertEquals(SplitSidePull(distance = -40f, armed = false), SplitSidePull.compute(travel = -40f))
        val arm = SplitStyle.sideTravel
        assertTrue(SplitSidePull.compute(travel = arm).armed)
        assertEquals(arm, SplitSidePull.compute(travel = arm).distance, 0.0001f)
        val far = SplitSidePull.compute(travel = arm + 40f)
        assertEquals(arm + 40f * SplitStyle.overshootGive, far.distance, 0.0001f)
        assertEquals(
            -(arm + SplitStyle.overshootCap),
            SplitSidePull.compute(travel = -2000f).distance,
            0.0001f,
        )
        assertEquals(SplitSidePull(0f, false), SplitSidePull.compute(0f))
        assertEquals(SplitSidePull(-arm, true), SplitSidePull.compute(-arm))
        assertEquals(-(arm + 40f), SplitSidePull.compute(-500f).distance, 0.0001f)
    }

    @Test
    fun pulledPanesPartAndOnlyTheStayingOneComesBack() {
        val controller = SplitController()
        controller.size = Size(400f, 800f)
        assertEquals(Offset.Zero, controller.pullOffset(SplitPane.FIRST, staying = SplitPane.SECOND, progress = 0.5f))
        controller.apply(SplitSidePull(distance = 60f, armed = false))
        assertEquals(30f, controller.pullOffset(SplitPane.FIRST, staying = null, progress = 0f).x, 0.001f)
        assertEquals(-30f, controller.pullOffset(SplitPane.SECOND, staying = null, progress = 0f).x, 0.001f)
        assertEquals(0f, controller.pullOffset(SplitPane.SECOND, staying = SplitPane.SECOND, progress = 1f).x, 0.001f)
        assertEquals(30f, controller.pullOffset(SplitPane.FIRST, staying = SplitPane.SECOND, progress = 0f).x, 0.001f)
        assertEquals(400f, controller.pullOffset(SplitPane.FIRST, staying = SplitPane.SECOND, progress = 1f).x, 0.001f)
        controller.sideBySide = true
        assertEquals(Offset(0f, 30f), controller.pullOffset(SplitPane.FIRST, staying = null, progress = 0f))
        assertEquals(Offset(0f, 800f), controller.pullOffset(SplitPane.FIRST, staying = SplitPane.SECOND, progress = 1f))

        controller.size = Size.Zero
        controller.sideBySide = false
        assertEquals(Offset(0f, 0f), controller.pullOffset(SplitPane.FIRST, staying = SplitPane.SECOND, progress = 1f))
    }

    // MARK: - Controller state

    @Test
    fun controllerResetReturnsEveryValueToRest() {
        val haptics = mutableListOf<SplitHaptic>()
        val controller = SplitController { haptics += it }
        controller.ratio = 0.7f
        controller.dragging = true
        controller.closeProgress = 0.5f
        controller.armed = true
        controller.closing = true
        controller.closeShut = 0.2f
        controller.axis = SplitHandleAxis.RESIZE
        controller.apply(SplitSidePull(distance = 30f, armed = true))
        controller.freezeContent(0.4f)

        haptics.clear()
        controller.reset(0.6f)

        assertEquals(0.6f, controller.ratio, 0.0001f)
        assertFalse(controller.dragging)
        assertEquals(0.6f, controller.dragStartRatio, 0.0001f)
        assertNull(controller.closingPane)
        assertEquals(0f, controller.closeProgress, 0f)
        assertFalse(controller.armed)
        assertFalse(controller.closing)
        assertEquals(0f, controller.closeShut, 0f)
        assertNull(controller.axis)
        assertEquals(0f, controller.sidePull, 0f)
        assertEquals(0f, controller.shownSidePull, 0f)
        assertFalse(controller.sideArmed)
        assertNull(controller.contentRatio)
        assertTrue(haptics.isEmpty())
    }

    @Test
    fun applyRaisesAndClearsTheArmingHapticOnlyOnChanges() {
        val haptics = mutableListOf<SplitHaptic>()
        val controller = SplitController { haptics += it }
        controller.apply(SplitHandleDrag(0.4f, null, 0f, false))
        controller.apply(SplitHandleDrag(0.2f, SplitPane.FIRST, 0.5f, false))
        assertTrue(haptics.isEmpty())
        controller.apply(SplitHandleDrag(0.15f, SplitPane.FIRST, 1f, true))
        assertEquals(listOf(SplitHaptic.RIGID), haptics)
        controller.apply(SplitHandleDrag(0.15f, SplitPane.FIRST, 1f, true))
        assertEquals(listOf(SplitHaptic.RIGID), haptics)
        controller.apply(SplitHandleDrag(0.18f, SplitPane.FIRST, 0.8f, false))
        assertEquals(listOf(SplitHaptic.RIGID, SplitHaptic.LIGHT), haptics)

        controller.apply(SplitSidePull(30f, armed = false))
        assertTrue(haptics.size == 2)
        controller.apply(SplitSidePull(70f, armed = true))
        assertEquals(listOf(SplitHaptic.RIGID, SplitHaptic.LIGHT, SplitHaptic.RIGID), haptics)
        controller.apply(SplitSidePull(80f, armed = true))
        assertEquals(3, haptics.size)
        controller.apply(SplitSidePull(40f, armed = false))
        assertEquals(SplitHaptic.LIGHT, haptics.last())
        controller.endSidePull()
        assertEquals(0f, controller.sidePull, 0f)
        assertFalse(controller.sideArmed)
        assertEquals(4, haptics.size)
    }

    @Test
    fun contentFreezeIsEpochGuarded() {
        val controller = SplitController()
        controller.ratio = 0.5f
        controller.beginDrag()
        assertTrue(controller.dragging)
        assertEquals(0.5f, controller.contentRatio)
        val first = controller.freezeContent(0.5f)
        assertEquals(0.5f, controller.contentRatio)
        controller.ratio = 0.4f
        val second = controller.freezeContent(2f / 3f)
        assertEquals(2f / 3f, controller.contentRatio)
        assertTrue(second != first)
        controller.endContentFreeze(first)
        assertEquals(2f / 3f, controller.contentRatio!!, 0.0001f)
        controller.endContentFreeze(second)
        assertNull(controller.contentRatio)
    }

    @Test
    fun beginDragFreezesAtTheDragStartAndClearsClosingState() {
        val controller = SplitController()
        controller.ratio = 1f / 3f
        controller.closingPane = SplitPane.SECOND
        controller.closeProgress = 0.5f
        controller.armed = true
        controller.closing = true
        controller.closeShut = 0.1f
        controller.beginDrag()
        assertTrue(controller.dragging)
        assertEquals(1f / 3f, controller.dragStartRatio, 0.0001f)
        assertNull(controller.closingPane)
        assertEquals(0f, controller.closeProgress, 0f)
        assertFalse(controller.armed)
        assertFalse(controller.closing)
        assertEquals(0f, controller.closeShut, 0f)
        assertEquals(1f / 3f, controller.contentRatio!!, 0.0001f)
    }

    @Test
    fun beginClosingKeepsThePaneForItsDimAndFinishClosingClearsEverything() {
        val controller = SplitController()
        controller.beginClosing()
        assertFalse(controller.closing)
        controller.closingPane = SplitPane.FIRST
        controller.dragging = true
        controller.armed = true
        controller.freezeContent(0.5f)
        controller.apply(SplitSidePull(30f, armed = true))
        controller.beginClosing()
        assertTrue(controller.closing)
        assertFalse(controller.dragging)
        assertEquals(SplitPane.FIRST, controller.closingPane)
        assertNull(controller.contentRatio)
        assertTrue(controller.armed)
        controller.finishClosing()
        assertFalse(controller.closing)
        assertFalse(controller.dragging)
        assertNull(controller.closingPane)
        assertEquals(0f, controller.closeProgress, 0f)
        assertFalse(controller.armed)
        assertEquals(0f, controller.closeShut, 0f)
        assertEquals(0f, controller.sidePull, 0f)
        assertFalse(controller.sideArmed)
        assertNull(controller.contentRatio)
    }

    @Test
    fun geometryAndPillDragStateFollowTheController() {
        val controller = SplitController()
        controller.size = Size(400f, 800f)
        controller.sideBySide = false
        controller.ratio = 0.5f
        assertEquals(0.5f, controller.geometry.ratio, 0f)
        assertEquals(786f, controller.geometry.usable, 0f)
        controller.ratio = 0.4f
        assertEquals(0.4f, controller.geometry.ratio, 0f)
        controller.closeShut = 0.5f
        assertEquals(7f, controller.geometry.gap, 0f)

        controller.pillDrag = SplitPillDrag.Moved(Size(4f, 12f))
        assertEquals(SplitPillDrag.Moved(Size(4f, 12f)), controller.pillDrag)
        controller.pillDrag = SplitPillDrag.Ended(Size(4f, 20f))
        assertEquals(SplitPillDrag.Ended(Size(4f, 20f)), controller.pillDrag)
        controller.pillDrag = SplitPillDrag.Cancelled
        assertEquals(SplitPillDrag.Cancelled, controller.pillDrag)
        controller.pillDrag = null
        assertNull(controller.pillDrag)

        controller.haptic(SplitHaptic.MEDIUM)
    }

    @Test
    fun controllerHapticCallbackReceivesDirectHaptics() {
        val haptics = mutableListOf<SplitHaptic>()
        val controller = SplitController { haptics += it }
        controller.haptic(SplitHaptic.MEDIUM)
        controller.haptic(SplitHaptic.SOFT)
        assertEquals(listOf(SplitHaptic.MEDIUM, SplitHaptic.SOFT), haptics)
    }

    // MARK: - Swap leap

    @Test
    fun swapLeapStartsAndEndsAtRest() {
        val start = SplitSwapLeap(0f)
        assertEquals(SplitSwapLeap.Pose(), start.leaper)
        assertEquals(SplitSwapLeap.Pose(), start.other)
        assertEquals(1f, start.opacity, 0.0001f)

        val end = SplitSwapLeap(1f)
        for (pose in listOf(end.leaper, end.other)) {
            assertEquals(1f, pose.travel, 0.0001f)
            assertEquals(0f, pose.bounce, 0.001f)
            assertEquals(1f, pose.scale, 0.001f)
            assertEquals(0f, pose.arc, 0f)
            assertEquals(0.0, pose.tilt, 0.0001)
            assertEquals(0.0, pose.pitch, 0.0001)
            assertEquals(0.0, pose.dim, 0.0001)
        }
        assertEquals(0f, end.opacity, 0.0001f)

        val middle = SplitSwapLeap(0.4f)
        assertTrue("The leaping page comes forward", middle.leaper.scale > 1f)
        assertTrue("The other one makes room", middle.other.scale < 0.85f)
        assertEquals(1f, middle.opacity, 0.0001f)
    }

    @Test
    fun swapLeapClampsTimeAndFadesOutAtTheEnd() {
        assertEquals(SplitSwapLeap.Pose(), SplitSwapLeap(-1f).leaper)
        assertEquals(1f, SplitSwapLeap(-1f).opacity, 0f)
        assertEquals(SplitSwapLeap(1f).leaper, SplitSwapLeap(2f).leaper)
        assertEquals(0f, SplitSwapLeap(2f).opacity, 0f)
        val fade = SplitSwapLeap(0.93f)
        assertTrue(fade.opacity > 0f && fade.opacity < 1f)
        assertEquals(0.0, SplitSwapLeap(0.9f).other.dim, 0.0001) // behind ends at 0.64
        assertTrue(SplitSwapLeap(0.3f).other.dim > 0.0)
    }

    @Test
    fun swapLeapCompanionValuesAndSnapshotDefaults() {
        assertEquals(0.44, SplitSwapLeap.duration, 0.0)
        assertEquals(0.57, SplitSwapLeap.landing, 0.0)
        val picture = SplitSwapPicture()
        assertNull(picture.image)
        assertNull(picture.settled)
        assertEquals(Color.Black, picture.color)
        assertEquals(Rect.Zero, picture.from)
        assertEquals(Rect.Zero, picture.to)
        assertEquals(0f, picture.shift, 0f)
        val snapshot = SplitSwapSnapshot("split", picture, picture, SplitPane.FIRST)
        assertFalse(snapshot.fadesOnly)
        snapshot.fadesOnly = true
        assertTrue(snapshot.fadesOnly)
    }

    // MARK: - Card layout and flight

    @Test
    fun cardLayoutPagesAndPortraitFrames() {
        val layout = SplitCardLayout(
            screen = Size(400f, 800f),
            top = 24f,
            leading = 0f,
            trailing = 0f,
        )
        assertFalse(layout.sideBySide)
        assertRect(rect(0f, 24f, 400f, 776f), layout.page)

        val card = layout.frames(ratio = 0.5f, lift = 1f)
        assertRect(rect(0f, 24f, 400f, 776f), card.visible)
        assertRect(rect(0f, 24f, 400f, 369f), card.first)
        assertRect(rect(0f, 407f, 400f, 393f), card.second)

        val screen = layout.frames(ratio = 0.5f, lift = 0f)
        assertRect(rect(0f, 0f, 400f, 800f), screen.visible)
        assertRect(rect(0f, 0f, 400f, 393f), screen.first)
        assertRect(rect(0f, 407f, 400f, 393f), screen.second)

        val cut = layout.frames(ratio = 0.5f, lift = 1f, cut = 200f)
        assertRect(rect(0f, 24f, 400f, 576f), cut.visible)
        val whole = 776f - 14f
        val share = (whole - 200f) / whole
        val middle = 24f + (786f * 0.5f - 24f) * share
        assertEquals(24f, cut.first.top, 0.001f)
        assertEquals(middle - 24f, cut.first.height, 0.001f)
        assertEquals(middle + 14f, cut.second.top, 0.001f)
        assertEquals(600f - middle - 14f, cut.second.height, 0.001f)
        assertTrue(cut.second.height > 0f)
    }

    @Test
    fun cardLayoutLandscapeFramesRemoveTheSideStripsOnLift() {
        val layout = SplitCardLayout(
            screen = Size(800f, 400f),
            top = 0f,
            leading = 20f,
            trailing = 20f,
        )
        assertTrue(layout.sideBySide)
        assertRect(rect(20f, 0f, 760f, 400f), layout.page)
        val card = layout.frames(ratio = 0.5f, lift = 1f)
        assertRect(rect(20f, 0f, 760f, 400f), card.visible)
        assertRect(rect(20f, 0f, 373f, 400f), card.first)
        assertRect(rect(407f, 0f, 373f, 400f), card.second)
        val screen = layout.frames(ratio = 0.5f, lift = 0f)
        assertRect(rect(0f, 0f, 800f, 400f), screen.visible)
        assertRect(rect(0f, 0f, 393f, 400f), screen.first)
        assertRect(rect(407f, 0f, 393f, 400f), screen.second)
    }

    @Test
    fun cardLayoutClampsHugeCutAndZeroScreen() {
        val zero = SplitCardLayout(Size.Zero, 0f, 0f, 0f)
        assertFalse(zero.sideBySide)
        assertEquals(1f, zero.page.width, 0f)
        assertEquals(1f, zero.page.height, 0f)
        val zeroFrames = zero.frames(ratio = 0.5f, lift = 1f)
        assertRect(Rect.Zero, zeroFrames.visible)
        assertEquals(0f, zeroFrames.first.width, 0f)
        assertEquals(0f, zeroFrames.second.width, 0f)

        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val huge = layout.frames(ratio = 0.5f, lift = 1f, cut = 2000f)
        assertEquals(0f, huge.visible.height, 0f)
        assertEquals(0f, huge.first.height, 0f)
        assertEquals(0f, huge.second.height, 0f)
    }

    @Test
    fun cardLayoutTabletFramesHoldTheSameRules() {
        val layout = SplitCardLayout(Size(1024f, 1366f), 24f, 0f, 0f)
        val card = layout.frames(ratio = 1f / 3f, lift = 1f)
        assertEquals(1024f, card.visible.width, 0f)
        assertEquals(1342f, card.visible.height, 0f)
        assertEquals(24f + card.first.height + 14f, card.second.top, 0.001f)
        assertEquals(1366f, card.second.bottom, 0.001f)
        val landscape = SplitCardLayout(Size(1366f, 1024f), 24f, 20f, 20f)
        val wide = landscape.frames(ratio = 2f / 3f, lift = 1f)
        assertRect(rect(20f, 24f, 1326f, 1000f), wide.visible)
        assertEquals(20f, wide.first.left, 0f)
        assertEquals(wide.first.right + 14f, wide.second.left, 0.001f)
        assertEquals(1346f, wide.second.right, 0.001f)
    }

    @Test
    fun cardLayoutRadiiUseOuterAtTheEdgesAndInnerAtTheGap() {
        val portrait = SplitCardLayout(Size(400f, 800f), 0f, 0f, 0f)
        assertEquals(
            SplitPaneRadii(16f, 36f, 36f, 16f),
            portrait.radii(SplitPane.FIRST, outer = 16f, inner = 36f),
        )
        assertEquals(
            SplitPaneRadii(36f, 16f, 16f, 36f),
            portrait.radii(SplitPane.SECOND, outer = 16f, inner = 36f),
        )
        val landscape = SplitCardLayout(Size(800f, 400f), 0f, 0f, 0f)
        assertEquals(
            SplitPaneRadii(16f, 16f, 36f, 36f),
            landscape.radii(SplitPane.FIRST, outer = 16f, inner = 36f),
        )
        assertEquals(
            SplitPaneRadii(36f, 36f, 16f, 16f),
            landscape.radii(SplitPane.SECOND, outer = 16f, inner = 36f),
        )
    }

    @Test
    fun flightFramesInterpolateTheOuterCornerAndKeepTheCut() {
        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val atScreen = layout.flightFrames(
            ratio = 0.5f,
            flight = SplitFlight(lift = 0f, cut = 0f, corner = 16f, cover = 0.0),
            screenRadius = 40f,
        )
        assertEquals(40f, atScreen.outer, 0.0001f)
        assertRect(rect(0f, 0f, 400f, 800f), atScreen.frames.visible)

        val mid = layout.flightFrames(
            ratio = 0.5f,
            flight = SplitFlight(lift = 0.5f, cut = 100f, corner = 16f, cover = 0.5),
            screenRadius = 40f,
        )
        assertEquals(28f, mid.outer, 0.0001f)
        assertRect(rect(0f, 12f, 400f, 688f), mid.frames.visible)
        assertEquals(12f, mid.frames.first.top, 0.001f)

        val atCard = layout.flightFrames(
            ratio = 0.5f,
            flight = SplitFlight(lift = 1f, cut = 0f, corner = 16f, cover = 0.0),
            screenRadius = 40f,
        )
        assertEquals(16f, atCard.outer, 0.0001f)
        assertRect(rect(0f, 24f, 400f, 776f), atCard.frames.visible)
        val clamped = layout.flightFrames(
            ratio = 0.5f,
            flight = SplitFlight(lift = 2f, cut = 0f, corner = 16f, cover = 0.0),
            screenRadius = 40f,
        )
        assertEquals(16f, clamped.outer, 0.0001f)
    }

    @Test
    fun paneFitKeepsThePaneSizeAndClosesItsWindow() {
        val landscape = SplitCardLayout(Size(800f, 400f), 0f, 20f, 0f)
        val frames = landscape.frames(ratio = 0.5f, lift = 0.5f)
        val geo = SplitGeometry(Size(800f, 400f), 0.5f, true, 14f)
        val resting = geo.paneFrame(SplitPane.FIRST)
        val firstFit = frames.paneFit(SplitPane.FIRST, resting, sideBySide = true)
        assertRect(resting, firstFit.frame)
        assertRect(rect(10f, 0f, 383f, 400f), firstFit.window!!)
        val secondRest = geo.paneFrame(SplitPane.SECOND)
        val secondFit = frames.paneFit(SplitPane.SECOND, secondRest, sideBySide = true)
        assertRect(rect(407f, 0f, 393f, 400f), secondFit.frame)
        assertRect(rect(0f, 0f, 393f, 400f), secondFit.window!!)

        val portrait = SplitCardLayout(Size(400f, 800f), 0f, 0f, 0f)
        val portraitFrames = portrait.frames(ratio = 0.5f, lift = 0.5f)
        val pGeo = SplitGeometry(Size(400f, 800f), 0.5f, false, 14f)
        val pFirst = portraitFrames.paneFit(SplitPane.FIRST, pGeo.paneFrame(SplitPane.FIRST), false)
        assertRect(rect(0f, 0f, 400f, 393f), pFirst.frame)
        assertRect(rect(0f, 0f, 400f, 393f), pFirst.window!!)
        val pSecond = portraitFrames.paneFit(SplitPane.SECOND, pGeo.paneFrame(SplitPane.SECOND), false)
        assertRect(rect(0f, 407f, 400f, 393f), pSecond.frame)
        assertRect(rect(0f, 0f, 400f, 393f), pSecond.window!!)
    }

    // MARK: - Card geometry

    @Test
    fun cardGeometryPlacesTheHalvesGapAndHandleOnTheCard() {
        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val geo = layout.cardGeometry(
            cardSize = Size(200f, 388f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
        )
        assertEquals(0.5f, geo.scale, 0.0001f)
        assertEquals(16f, geo.outer, 0.0001f)
        assertEquals(18f, geo.inner, 0.0001f)
        assertRect(rect(0f, 0f, 200f, 388f), geo.whole)
        assertRect(rect(0f, 0f, 200f, 184.5f), geo.first.frame)
        assertRect(rect(0f, 191.5f, 200f, 196.5f), geo.second.frame)
        assertEquals(100f, geo.handleCenter.x, 0.001f)
        assertEquals(188f, geo.handleCenter.y, 0.001f)
        assertEquals(20f, geo.handleWidth, 0.0001f)
        assertEquals(2.5f, geo.handleHeight, 0.0001f)
        assertEquals(0f, geo.handleOpacity, 0.0001f)
        assertEquals(0f, geo.first.top, 0f)
        assertEquals(0f, geo.second.top, 0f)
        assertEquals(0f, geo.first.leading, 0f)
        assertEquals(0f, geo.second.trailing, 0f)
        assertEquals(geo.first.radii, SplitPaneRadii(16f, 18f, 18f, 16f))
        assertEquals(geo.second.radii, SplitPaneRadii(18f, 16f, 16f, 18f))
    }

    /** In a group's hand a card is narrower than the page. */
    @Test
    fun aNarrowerCardIsFilledByBothHalves() {
        for ((layout, card) in listOf(
            SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f) to Size(170f, 388f),
            SplitCardLayout(Size(800f, 400f), 10f, 20f, 10f) to Size(330f, 195f),
            // A nearly square window: narrower than high, still side by side.
            SplitCardLayout(Size(1025f, 1024f), 24f, 0f, 0f) to Size(453f, 500f),
        )) {
            val geo = layout.cardGeometry(cardSize = card, ratio = 0.5f, corner = 16f, screenRadius = 40f)
            assertEquals(0.5f, geo.scale, 0.001f)
            assertRect(rect(0f, 0f, card.width, card.height), geo.whole)
            assertEquals(card.width, geo.second.frame.right, 0.01f)
            assertEquals(card.height, geo.second.frame.bottom, 0.01f)
            assertEquals(layout.sideBySide, layout.narrowedTo(card).sideBySide)
            assertEquals(layout.sideBySide, geo.first.frame.right < geo.second.frame.left)
        }
    }

    @Test
    fun cardGeometryLandscapeScalesTheGapAndPadsTheSideStrips() {
        val layout = SplitCardLayout(Size(800f, 400f), 10f, 20f, 10f)
        val geometry = layout.cardGeometry(
            cardSize = Size(385f, 195f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
        )
        assertEquals(0.5f, geometry.scale, 0.0001f)
        assertRect(rect(0f, 0f, 385f, 195f), geometry.whole)
        assertRect(rect(0f, 0f, 186.5f, 195f), geometry.first.frame)
        assertRect(rect(193.5f, 0f, 191.5f, 195f), geometry.second.frame)
        assertEquals(2.5f, geometry.handleWidth, 0.0001f)
        assertEquals(20f, geometry.handleHeight, 0.0001f)
        assertEquals(geometry.first.radii, SplitPaneRadii(16f, 16f, 18f, 18f))
        assertEquals(geometry.second.radii, SplitPaneRadii(18f, 18f, 16f, 16f))

        val grown = layout.cardGeometry(
            cardSize = Size(385f, 195f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
            expansion = 1f,
        )
        assertEquals(20f, grown.outer, 0.0001f)
        assertEquals(10f, grown.first.leading, 0.0001f)
        assertEquals(5f, grown.second.trailing, 0.0001f)
        assertEquals(5f, grown.first.top, 0.0001f)
        assertEquals(5f, grown.second.top, 0.0001f)
        assertEquals(0f, grown.first.trailing, 0f)
        assertEquals(0f, grown.second.leading, 0f)
    }

    @Test
    fun cardGeometryExpansionInterpolatesOuterCornerAndReachesTheScreen() {
        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val grown = layout.cardGeometry(
            cardSize = Size(200f, 388f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
            expansion = 1f,
        )
        assertEquals(20f, grown.outer, 0.0001f) // 40 scaled by 0.5
        assertRect(rect(0f, -12f, 200f, 400f), grown.whole)
        assertRect(rect(0f, -12f, 200f, 196.5f), grown.first.frame)
        assertRect(rect(0f, 191.5f, 200f, 196.5f), grown.second.frame)
        assertEquals(12f, grown.first.top, 0.0001f) // 24 * scale
        assertEquals(0f, grown.second.top, 0.0001f)
        assertEquals(188f, grown.handleCenter.y, 0.001f)
        assertEquals(0.5f, grown.handleOpacity, 0.0001f)

        val half = layout.cardGeometry(
            cardSize = Size(200f, 388f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
            expansion = 0.5f,
        )
        assertEquals(18f, half.outer, 0.0001f) // 16 + (20 - 16) * 0.5
        assertEquals(6f, half.first.top, 0.0001f)
    }

    @Test
    fun aCardCutAboveTheBarGrowsIntoTheLiveSplitsOwnPlace() {
        // 400 × 800 with a 24 dp status bar; the card stops 100 dp above the foot.
        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val grown = layout.cardGeometry(
            cardSize = Size(400f, 676f),
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
            expansion = 1f,
        )
        assertRect(rect(0f, -24f, 400f, 800f), grown.whole)
        assertRect(rect(0f, -24f, 400f, 393f), grown.first.frame)
        assertRect(rect(0f, 383f, 400f, 393f), grown.second.frame)
    }

    @Test
    fun cardGeometryHandlesZeroCardAndTabletSizes() {
        val layout = SplitCardLayout(Size(400f, 800f), 24f, 0f, 0f)
        val tiny = layout.cardGeometry(
            cardSize = Size.Zero,
            ratio = 0.5f,
            corner = 16f,
            screenRadius = 40f,
        )
        assertEquals(0f, tiny.scale, 0f)
        assertEquals(0f, tiny.first.frame.width, 0f)
        assertEquals(0f, tiny.second.frame.width, 0f)
        assertEquals(0f, tiny.handleOpacity, 0.0001f)

        val tablet = SplitCardLayout(Size(1024f, 1366f), 24f, 0f, 0f)
        val card = tablet.cardGeometry(
            cardSize = Size(512f, 671f),
            ratio = 1f / 3f,
            corner = 16f,
            screenRadius = 18f,
        )
        assertEquals(0.5f, card.scale, 0.0001f)
        assertTrue(card.first.frame.height > 0f)
        assertTrue(card.second.frame.height > 0f)
        assertEquals(card.first.frame.bottom + 7f, card.second.frame.top, 0.001f)
        assertEquals(card.whole.height, card.second.frame.bottom, 0.001f)
    }

    // MARK: - Swap pictures

    @Test
    fun swapPicturePlacementMovesFromOldPaneToNewPaneWithItsShift() {
        val geo = SplitGeometry(Size(400f, 800f), 0.5f, false, 14f)
        val picture = SplitSwapPicture(
            image = FakeBitmap(),
            settled = FakeBitmap(),
            color = Color.Red,
            from = rect(0f, 0f, 400f, 393f),
            to = rect(0f, 407f, 400f, 393f),
            shift = 10f,
        )
        val rest = swapPicturePlacement(SplitPane.FIRST, picture, SplitSwapLeap.Pose(), geo, 40f)
        assertEquals(400f, rest.width, 0.001f)
        assertEquals(393f, rest.height, 0.001f)
        assertEquals(200f, rest.centerX, 0.001f)
        assertEquals(196.5f, rest.centerY, 0.001f)
        assertEquals(SplitStyle.paneRadii(SplitPane.FIRST, false, 40f), rest.radii)
        assertEquals(400f, rest.image!!.width, 0.001f)
        assertEquals(393f, rest.image!!.height, 0.001f)
        assertEquals(0f, rest.image!!.offsetX, 0.001f)
        assertEquals(0f, rest.image!!.offsetY, 0.001f)
        assertEquals(393f, rest.settled!!.height, 0.001f)
        assertEquals(0f, rest.settled!!.offsetY, 0.001f)

        val landed = swapPicturePlacement(
            SplitPane.FIRST,
            picture,
            SplitSwapLeap.Pose(travel = 1f, scale = 1.2f, tilt = 5.0, pitch = 13.0, dim = 0.25),
            geo,
            40f,
        )
        assertEquals(200f, landed.centerX, 0.001f)
        assertEquals(603.5f, landed.centerY, 0.001f)
        assertEquals(SplitStyle.paneRadii(SplitPane.SECOND, false, 40f), landed.radii)
        assertEquals(10f, landed.image!!.offsetY, 0.001f)
        assertEquals(0f, landed.settled!!.offsetY, 0.001f)
        assertEquals(1.2f, landed.scale, 0.0001f)
        assertEquals(5.0, landed.tiltDegrees, 0.0001)
        assertEquals(-13.0, landed.pitchDegrees, 0.0001)
        assertEquals(0.25, landed.dim, 0.0001)
    }

    @Test
    fun swapPicturePlacementLeansAndOrbitsTheOtherWayRoundForEachSide() {
        val geo = SplitGeometry(Size(800f, 400f), 0.5f, true, 14f)
        val picture = SplitSwapPicture(
            image = FakeBitmap(),
            from = rect(0f, 0f, 393f, 400f),
            to = rect(407f, 0f, 393f, 400f),
        )
        val pose = SplitSwapLeap.Pose(travel = 0f, bounce = 0f, arc = 1f, tilt = 5.0, pitch = 13.0)
        val first = swapPicturePlacement(SplitPane.FIRST, picture, pose, geo, 40f)
        assertEquals(196.5f, first.centerX, 0.001f)
        assertEquals(200f - 400f * 0.09f, first.centerY, 0.001f)
        assertEquals(-5.0, first.tiltDegrees, 0.0001)
        assertEquals(13.0, first.pitchDegrees, 0.0001)
        assertEquals(0.6, first.shadowAlpha, 0.0001)
        assertEquals(26f, first.shadowRadius, 0.001f)
        assertEquals(18f, first.shadowY, 0.001f)
        val second = swapPicturePlacement(SplitPane.SECOND, picture, pose, geo, 40f)
        assertEquals(603.5f, second.centerX, 0.001f)
        assertEquals(200f - 400f * 0.09f, second.centerY, 0.001f)
        assertEquals(5.0, second.tiltDegrees, 0.0001)
        assertEquals(-13.0, second.pitchDegrees, 0.0001)

        val bounced = swapPicturePlacement(
            SplitPane.FIRST,
            picture,
            SplitSwapLeap.Pose(travel = 0f, bounce = 0.01f),
            geo,
            40f,
        )
        assertEquals(196.5f + 800f * 0.01f, bounced.centerX, 0.001f)
        assertEquals(200f, bounced.centerY, 0.001f)
    }

    @Test
    fun swapPicturePlacementFallsBackToThePortraitArcAndBounceAxes() {
        val geo = SplitGeometry(Size(400f, 800f), 0.5f, false, 14f)
        val picture = SplitSwapPicture(from = rect(0f, 0f, 400f, 393f), to = rect(0f, 407f, 400f, 393f))
        val arc = swapPicturePlacement(
            SplitPane.FIRST,
            picture,
            SplitSwapLeap.Pose(travel = 0f, arc = 1f),
            geo,
            40f,
        )
        assertEquals(200f + 400f * 0.08f, arc.centerX, 0.001f)
        assertEquals(196.5f, arc.centerY, 0.001f)
        val bounce = swapPicturePlacement(
            SplitPane.FIRST,
            picture,
            SplitSwapLeap.Pose(travel = 0f, bounce = 0.01f),
            geo,
            40f,
        )
        assertEquals(200f, bounce.centerX, 0.001f)
        assertEquals(196.5f + 800f * 0.01f, bounce.centerY, 0.001f)
        assertNull(arc.image)
        assertNull(arc.settled)
        assertEquals(
            -5.0,
            swapPicturePlacement(
                SplitPane.SECOND,
                picture,
                SplitSwapLeap.Pose(tilt = 5.0, pitch = 13.0),
                geo,
                40f,
            ).tiltDegrees,
            0.0001,
        )
        assertEquals(
            13.0,
            swapPicturePlacement(
                SplitPane.SECOND,
                picture,
                SplitSwapLeap.Pose(tilt = 5.0, pitch = 13.0),
                geo,
                40f,
            ).pitchDegrees,
            0.0001,
        )
    }

    @Test
    fun splitCardPoseMapsTheVisiblePageOntoItsCard() {
        val pose = splitCardPoseFor(
            screen = Size(400f, 800f),
            page = rect(10f, 20f, 380f, 780f),
            card = rect(60f, 100f, 280f, 200f),
            cardCorner = 16f,
        )
        val scale = 280f / 380f
        assertEquals(280f / 380f, pose.scale, 0.0001f)
        assertEquals(0f, pose.x, 0.001f)
        assertEquals(-700f + 780f * scale, pose.y, 0.001f)
        assertEquals(780f - 200f / scale, pose.cut, 0.001f)
        assertEquals(16f / scale, pose.corner, 0.001f)
        // The map agrees with the layer transform: page centre lands on card centre.
        val mappedX = 200f + (200f - 200f) * pose.scale + pose.x
        assertEquals(200f, mappedX, 0.001f)
        val mappedTop = 800f + (20f - 800f) * pose.scale + pose.y
        assertEquals(100f, mappedTop, 0.001f)
        val visibleHeight = 780f - pose.cut
        assertEquals(200f, visibleHeight * pose.scale, 0.001f)

        // Zero page width falls back safely to scale 1 with no cut.
        val zero = splitCardPoseFor(Size(400f, 800f), Rect.Zero, rect(0f, 0f, 10f, 10f), 16f)
        assertEquals(1f, zero.scale, 0.0001f)
        assertEquals(0f, zero.cut, 0.0001f)
    }

    @Test
    fun pagesLeavingSplitsAreTheBackgroundHalves() {
        val old = listOf(
            OpenSplit("s1", "a", "b"),
            OpenSplit("s2", "c", "d"),
        )
        val new = listOf(OpenSplit("s2", "d", "e"))
        assertEquals(
            listOf("a", "b"),
            pagesLeavingSplits(old, new, activeId = "c"),
        )
        assertEquals(
            listOf("a", "b", "c"),
            pagesLeavingSplits(old, new, activeId = null),
        )
        assertEquals(emptyList<String>(), pagesLeavingSplits(old, old, activeId = "a"))
        assertEquals(listOf("a", "b", "c", "d"), pagesLeavingSplits(old, emptyList(), activeId = null))
    }

    @Test
    fun swapPicturePlacementIsSafeAtZeroSizeAndWithNoPictures() {
        val geo = SplitGeometry(Size.Zero, 0.5f, false, 14f)
        val picture = SplitSwapPicture(shift = 5f)
        val place = swapPicturePlacement(SplitPane.FIRST, picture, SplitSwapLeap.Pose(), geo, 0f)
        assertEquals(0f, place.width, 0f)
        assertEquals(0f, place.height, 0f)
        assertEquals(0f, place.centerX, 0f)
        assertEquals(0f, place.centerY, 0f)
        assertNull(place.image)
        assertNull(place.settled)
        assertEquals(0.0, place.shadowAlpha, 0.0)
    }

    @Test
    fun barPlaceIsRaisedOnlyAwayFromTheBottom() {
        val split = OpenSplit(id = "s", firstId = "a", secondId = "b", ratio = 0.4f)
        assertNull(RaisedBarPlace.of("x", null, sideBySide = false))
        assertNull(RaisedBarPlace.of("b", split, sideBySide = false))
        assertEquals(RaisedBarPlace(SplitPane.FIRST, 0.4f), RaisedBarPlace.of("a", split, sideBySide = false))
        assertEquals(RaisedBarPlace(SplitPane.SECOND, 0.4f), RaisedBarPlace.of("b", split, sideBySide = true))
        assertEquals(1f, RaisedBarPlace.fade(0f, 400f), 0f)
        assertEquals(0.5f, RaisedBarPlace.fade(-100f, 400f), 0f)
        assertEquals(0f, RaisedBarPlace.fade(390f, 400f), 0f)
        assertEquals(1f, RaisedBarPlace.fade(10f, 0f), 0f)
    }
}
