package de.kjell.zencompanion.ui.browser

import de.kjell.zencompanion.engine.PageView
import de.kjell.zencompanion.util.PageTitle

/** One place a long press on Back or Forward offers. */
internal data class PageHistoryEntry(
    val target: Target,
    val title: String,
    val url: String,
) {
    sealed interface Target {
        /** The page still under the error panel. */
        data object Reveal : Target

        /** A document of this tab, by its place in the tab's whole list. */
        data class Place(val index: Int) : Target

        /** The tab a link opened this one from. */
        data object Opener : Target
    }
}

private const val BLANK = "about:blank"

private fun entry(index: Int, place: PageView.Place) = PageHistoryEntry(
    target = PageHistoryEntry.Target.Place(index),
    title = PageTitle.headline(place.title, place.url),
    url = place.url,
)

/**
 * Where Back leads, the nearest first, exactly as tapping it again and again
 * would go: the page under an error panel, the tab's own pages, and the tab
 * that opened this one.
 */
internal fun entriesBehind(
    places: PageView.Places?,
    /** An error covers the current page, which Back would show again. */
    reveals: Boolean,
    opener: PageHistoryEntry?,
): List<PageHistoryEntry> = buildList {
    if (places != null) {
        if (reveals) {
            places.all.getOrNull(places.current)?.takeIf { it.url != BLANK }?.let {
                add(entry(places.current, it).copy(target = PageHistoryEntry.Target.Reveal))
            }
        }
        for (index in places.current - 1 downTo 0) {
            places.all[index].takeIf { it.url != BLANK }?.let { add(entry(index, it)) }
        }
    }
    opener?.let(::add)
}

/** Where Forward leads, the nearest first. */
internal fun entriesAhead(places: PageView.Places?): List<PageHistoryEntry> =
    places?.all.orEmpty().withIndex()
        .filter { (index, place) -> index > places!!.current && place.url != BLANK }
        .map { (index, place) -> entry(index, place) }
