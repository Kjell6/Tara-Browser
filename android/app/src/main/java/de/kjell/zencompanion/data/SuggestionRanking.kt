package de.kjell.zencompanion.data

import kotlin.math.ln
import kotlin.math.pow

/** A page from the history with what it is worth as a suggestion right now. */
data class RankedVisit(val visit: BrowserVisit, val value: Double)

/** One row of the mixed list: a page or one of the engine's phrases. */
internal sealed interface RankedRow {
    data class Page(val visit: BrowserVisit) : RankedRow
    data class Phrase(val text: String) : RankedRow
}

/**
 * How the address field orders pages and the engine's phrases in one list.
 *
 * A visit is one point and loses half of it every 30 days, so a page opened
 * daily beats one opened once yesterday, and a page left alone for a year
 * counts for next to nothing (Firefox's "frecency"). The engine's phrases get
 * points on the same scale, the first the most, so the two mix (as in Chrome)
 * instead of one block following the other.
 *
 * iOS port: `SuggestionRanking` in `Browser/BrowserHistory.swift`.
 */
internal object SuggestionRanking {
    private const val HALF_LIFE_DAYS = 30.0
    private const val DAY_MS = 86_400_000.0

    /** A site whose name starts with the typed text is most likely meant. */
    private const val SITE_NAME_FACTOR = 2.0
    const val MAX_PAGES = 3

    /** This many pages may stand before the engine's first phrase. */
    private const val MAX_LEADING_PAGES = 2

    /** The engine's phrases in its own order, each worth a third of the last. */
    fun phraseValue(index: Int): Double = 4 * 3.0.pow(-index)

    fun value(visit: BrowserVisit, namesSite: Boolean, now: Long): Double =
        points(visit, now) * if (namesSite) SITE_NAME_FACTOR else 1.0

    /** What the visits are worth at [now]. */
    fun points(visit: BrowserVisit, now: Long): Double {
        val days = (now - visit.lastVisited).coerceAtLeast(0) / DAY_MS
        return (visit.points ?: estimate(visit)) * decay(days)
    }

    /**
     * Two records of one page put together, as of the later one. Null while
     * neither counted points: the estimate then has more to go by.
     */
    fun sum(a: BrowserVisit, b: BrowserVisit): Double? {
        if (a.points == null && b.points == null) return null
        val last = maxOf(a.lastVisited, b.lastVisited)
        return points(a, last) + points(b, last)
    }

    private fun decay(days: Double): Double = 2.0.pow(-days / HALF_LIFE_DAYS)

    /**
     * A page from before points were counted: its visits spread evenly from the
     * first to the last, or one a day when the first is not known.
     */
    private fun estimate(visit: BrowserVisit): Double {
        val count = visit.visits.coerceAtLeast(1).toDouble()
        if (visit.firstVisited == 0L) return (1 - decay(count)) / (1 - decay(1.0))
        val days = (visit.lastVisited - visit.firstVisited) / DAY_MS
        if (days <= 1) return count
        return (count * (1 - decay(days)) / (days / HALF_LIFE_DAYS * ln(2.0))).coerceAtLeast(1.0)
    }

    /**
     * One list, best first. The pages are there at once; the engine's phrases
     * take their places between them when the answer arrives.
     */
    fun mixed(pages: List<RankedVisit>, phrases: List<String>, limit: Int): List<RankedRow> {
        // A page's row already prints its name and address, so a phrase that
        // repeats either one is the same row twice.
        val named = HashSet<String>()
        pages.forEach {
            named += it.visit.title.lowercase()
            named += it.visit.displayAddress.lowercase()
        }
        val unseen = phrases.filter { named.add(it.lowercase()) }
        val rows = merged(pages, unseen, limit)
        // A page that found no room must not take its phrase with it.
        if (rows.count { it is RankedRow.Page } == pages.size) return rows
        return mixed(pages.dropLast(1), phrases, limit)
    }

    private fun merged(pages: List<RankedVisit>, phrases: List<String>, limit: Int): List<RankedRow> {
        val ranked = pages.mapIndexed { index, page ->
            if (index < MAX_LEADING_PAGES) page else page.copy(value = minOf(page.value, phraseValue(1)))
        }
        val rows = mutableListOf<RankedRow>()
        var page = 0
        var phrase = 0
        while (rows.size < limit && (page < ranked.size || phrase < phrases.size)) {
            if (page < ranked.size && (phrase >= phrases.size || ranked[page].value > phraseValue(phrase))) {
                rows += RankedRow.Page(ranked[page++].visit)
            } else {
                rows += RankedRow.Phrase(phrases[phrase++])
            }
        }
        return rows
    }
}
