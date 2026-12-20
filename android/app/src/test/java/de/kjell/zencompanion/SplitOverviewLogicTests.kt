package de.kjell.zencompanion

import androidx.compose.ui.geometry.Size
import de.kjell.zencompanion.data.OpenPage
import de.kjell.zencompanion.data.OpenSplit
import de.kjell.zencompanion.data.OpenTab
import de.kjell.zencompanion.ui.screens.GridCardAspect
import de.kjell.zencompanion.ui.screens.SplitCardLayout
import de.kjell.zencompanion.ui.screens.cardMatchesId
import de.kjell.zencompanion.ui.screens.overviewVisibleTabs
import de.kjell.zencompanion.ui.screens.splitGridAspect
import de.kjell.zencompanion.ui.screens.splitPickerChoices
import de.kjell.zencompanion.ui.screens.splitPickerMetrics
import de.kjell.zencompanion.ui.screens.tabCardTitle
import de.kjell.zencompanion.ui.screens.tabGridAspect
import de.kjell.zencompanion.ui.screens.tabMenuPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure logic behind the split tab-switcher card and the second-half picker:
 * which pages a card stands for, its menu page and name, grid shape, picker
 * choices and the picker's card-layout numbers across portrait, landscape,
 * tablets and safe-area strips.
 */
class SplitOverviewLogicTests {
    private fun page(
        id: String,
        url: String = "https://$id.example/",
        title: String = id.uppercase(),
        lastUsedAt: Long = 1L,
        privateProfile: String? = null,
    ) = OpenPage(
        id = id,
        url = url,
        title = title,
        lastUsedAt = lastUsedAt,
        privateProfile = privateProfile,
    )

    private fun splitTab(first: OpenPage, second: OpenPage, ratio: Float = 0.5f) = OpenTab(
        id = "split",
        split = OpenSplit(id = "split", firstId = first.id, secondId = second.id, ratio = ratio),
        pages = listOf(first, second),
    )

    private fun normalTab(page: OpenPage) = OpenTab(id = page.id, split = null, pages = listOf(page))

    @Test
    fun aCardMatchesItsTabAndEitherHalfOfItsSplit() {
        val first = page("a")
        val second = page("b")
        val tab = splitTab(first, second)

        assertTrue(cardMatchesId(tab, "split"))
        assertTrue(cardMatchesId(tab, "a"))
        assertTrue(cardMatchesId(tab, "b"))
        assertFalse(cardMatchesId(tab, "c"))
        assertFalse(cardMatchesId(tab, null))
    }

    @Test
    fun excludingACardWorksByTabIdOrByPageId() {
        val a = page("a", lastUsedAt = 1)
        val b = page("b", lastUsedAt = 2)
        val c = page("c", lastUsedAt = 3)
        val tabs = listOf(normalTab(a), splitTab(b, c))

        assertEquals(listOf("a"), overviewVisibleTabs(tabs, "split").map { it.id })
        assertEquals(listOf("a"), overviewVisibleTabs(tabs, "c").map { it.id })
        assertEquals(listOf("a", "split"), overviewVisibleTabs(tabs, null).map { it.id })
        assertEquals(listOf("a", "split"), overviewVisibleTabs(tabs, "z").map { it.id })
    }

    @Test
    fun aSplitCardsNameJoinsBothHalvesAndKeepsPrivateHalvesAnonymous() {
        val a = page("a", title = "Alpha")
        val b = page("b", title = "Beta")
        val secret = page("p", title = "Secret", privateProfile = "private-1")

        assertEquals("Alpha", tabCardTitle(normalTab(a), "Private Tab", "New Page"))
        assertEquals("Private Tab", tabCardTitle(normalTab(secret), "Private Tab", "New Page"))
        assertEquals(
            "New Page",
            tabCardTitle(normalTab(page("blank", url = "", title = "")), "Private Tab", "New Page"),
        )
        assertEquals("Alpha · Beta", tabCardTitle(splitTab(a, b), "Private Tab", "New Page"))
        assertEquals("Private Tab · Beta", tabCardTitle(splitTab(secret, b), "Private Tab", "New Page"))
        assertEquals(
            "Private Tab",
            tabCardTitle(splitTab(secret, page("p2", privateProfile = "private-2")), "Private Tab", "New Page"),
        )
    }

    @Test
    fun aCardsMenuConcernsTheActiveHalfWhenTheSplitIsInFront() {
        val first = page("a")
        val second = page("b")
        val tab = splitTab(first, second)

        assertEquals("b", tabMenuPage(tab, "b").id)
        assertEquals("a", tabMenuPage(tab, "a").id)
        // Not the tab on screen (or no page on screen): the first half.
        assertEquals("a", tabMenuPage(tab, "other").id)
        assertEquals("a", tabMenuPage(tab, null).id)
    }

    @Test
    fun aSidewaysSplitGetsItsOwnGridShapeButAPortraitOneStaysTheCardShape() {
        val portrait = SplitCardLayout(Size(390f, 844f), top = 0f, leading = 0f, trailing = 0f)
        val landscape = SplitCardLayout(Size(844f, 390f), top = 0f, leading = 0f, trailing = 0f)
        val a = page("a")
        val b = page("b")

        assertEquals(GridCardAspect, splitGridAspect(portrait), 0.0001f)
        assertEquals(GridCardAspect, tabGridAspect(splitTab(a, b), portrait), 0.0001f)
        assertEquals(GridCardAspect, tabGridAspect(normalTab(a), landscape), 0.0001f)
        assertEquals(844f / 390f, splitGridAspect(landscape), 0.0001f)
        assertEquals(844f / 390f, tabGridAspect(splitTab(a, b), landscape), 0.0001f)
    }

    @Test
    fun aZeroSizedLayoutFallsBackToTheUsualCardShape() {
        val empty = SplitCardLayout(Size.Zero, top = 0f, leading = 0f, trailing = 0f)
        assertEquals(GridCardAspect, splitGridAspect(empty), 0.0001f)
    }

    @Test
    fun pickerOffersOtherOpenPagesNewestFirstWithoutTheFirstHalf() {
        val a = page("a", lastUsedAt = 10)
        val b = page("b", lastUsedAt = 30)
        val c = page("c", lastUsedAt = 20)
        val blank = page("blank", url = "", lastUsedAt = 99)

        val choices = splitPickerChoices(listOf(a, b, c, blank), excluding = "c")

        assertEquals(listOf("b", "a"), choices.map { it.id })
    }

    @Test
    fun pickerCardsUseTheDeckShapeOnAPortraitPane() {
        val metrics = splitPickerMetrics(
            width = 390f,
            height = 844f,
            pageAspect = 0.5f,
        )

        assertEquals(20f, metrics.bottom, 0.01f)
        assertEquals(24f, metrics.topPadding, 0.01f)
        assertEquals(390f, metrics.contentWidth, 0.01f)
        assertEquals(246.24f, metrics.cardWidth, 0.01f)
        assertEquals(492.48f, metrics.cardHeight, 0.01f)
        assertEquals(0.5f, metrics.aspect, 0.0001f)
    }

    @Test
    fun pickerCapsTheCardWidthInALandscapePane() {
        val metrics = splitPickerMetrics(
            width = 844f,
            height = 390f,
            pageAspect = 2.16f,
            safeBottom = 21f,
        )

        assertEquals(16f, metrics.bottom, 0.01f)
        assertEquals(24f, metrics.topPadding, 0.01f)
        assertEquals(280f, metrics.cardWidth, 0.01f)
        assertEquals(280f / 2.16f, metrics.cardHeight, 0.01f)
    }

    @Test
    fun pickerRespectsSafeStripsAndTopPaddingOnATablet() {
        val metrics = splitPickerMetrics(
            width = 1024f,
            height = 768f,
            pageAspect = 4f / 3f,
            safeTop = 24f,
            safeBottom = 20f,
            safeLeading = 24f,
            safeTrailing = 24f,
        )

        assertEquals(16f, metrics.bottom, 0.01f)
        assertEquals(36f, metrics.topPadding, 0.01f)
        assertEquals(976f, metrics.contentWidth, 0.01f)
        assertEquals(280f, metrics.cardWidth, 0.01f)
        assertEquals(210f, metrics.cardHeight, 0.01f)
    }

    @Test
    fun pickerKeepsTheMinimumCardAndClampsThePageShape() {
        val narrow = splitPickerMetrics(width = 100f, height = 100f, pageAspect = 1f)
        assertEquals(72f, narrow.cardWidth, 0.01f)
        assertEquals(72f, narrow.cardHeight, 0.01f)

        assertEquals(0.25f, splitPickerMetrics(390f, 844f, pageAspect = 0f).aspect, 0.0001f)
        assertEquals(3f, splitPickerMetrics(390f, 844f, pageAspect = 99f).aspect, 0.0001f)
        assertEquals(0.5f, splitPickerMetrics(390f, 844f, pageAspect = Float.NaN).aspect, 0.0001f)
    }

    @Test
    fun pickerTopAndBottomPaddingFollowTheSafeAreaRules() {
        val free = splitPickerMetrics(390f, 844f, 0.5f)
        assertEquals(24f, free.topPadding, 0.01f)
        assertEquals(20f, free.bottom, 0.01f)

        val tight = splitPickerMetrics(390f, 844f, 0.5f, safeTop = 40f, safeBottom = 10f)
        assertEquals(52f, tight.topPadding, 0.01f)
        assertEquals(16f, tight.bottom, 0.01f)

        val roomy = splitPickerMetrics(390f, 844f, 0.5f, safeBottom = 40f)
        assertEquals(32f, roomy.bottom, 0.01f)
    }
}
