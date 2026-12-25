package de.kjell.zencompanion.ui.browser.translation

/**
 * A sentence with links or bold words comes from `page-translation.js` with
 * those words in markers, `<span id="m1">`. Handed over as HTML, the engine
 * reads the sentence as a whole and puts the markers around the same words in
 * its answer.
 *
 * It does so word by word, though: a link can come back in several pieces, or
 * empty where the model left its words out. The page takes an answer only with
 * every marker once and in its place, so this puts the pieces in order, and
 * what cannot be put in order is translated in smaller parts.
 */
internal object MarkedText {
    private val token = Regex("""<span id="m(\d+)">|</span>""")
    private val entity = Regex("&(lt|gt|quot|apos|nbsp|amp|#39);")

    /** A sentence's end. A short word before the dot is an abbreviation, a number a date. */
    private val sentenceEnd = Regex("""(?<=\p{L}{3}|</span>|[)»”"])[.!?…]+["»”)]*\s+(?=[\p{Lu}\p{Lo}"„«“(<])|[。！？]+[」』）]*""")

    private sealed interface Item

    private class Words(val text: String) : Item

    private class Marker(val id: Int, val children: MutableList<Item> = ArrayList()) : Item {
        fun text(): String = children.joinToString("") { if (it is Marker) it.text() else (it as Words).text }
    }

    fun isMarked(text: String): Boolean = token.containsMatchIn(text)

    /** Translates [text] with [engine], which is told whether it gets HTML. */
    suspend fun translate(text: String, engine: suspend (text: String, html: Boolean) -> String): String {
        if (!isMarked(text)) return if (text.any(Char::isLetter)) engine(text, false) else text
        inOrder(text, engine(toHtml(text), true))?.let { return it }
        val sentences = sentences(text)
        if (sentences.size > 1) {
            return sentences.map { sentence ->
                val words = sentence.trimEnd()
                translate(words, engine) + sentence.substring(words.length)
            }.joinToString("")
        }
        return betweenMarkers(text) { part ->
            val words = part.trim()
            if (words.none(Char::isLetter)) part else part.replace(words, engine(words, false).trim())
        }
    }

    /** The engine's [answer] with every marker of [source] once and where it was; null when that cannot be. */
    fun inOrder(source: String, answer: String): String? {
        val asked = parse(source) ?: return null
        val given = parse(answer) ?: return null
        val labels = HashMap<Int, String>()
        val parents = HashMap<Int, Int>()
        each(asked) { marker, parent ->
            labels[marker.id] = marker.text()
            parents[marker.id] = parent.id
        }
        joinNeighbours(given)
        val best = HashMap<Int, Marker>()
        each(given) { marker, _ ->
            val label = labels[marker.id] ?: return null
            val before = best[marker.id]
            if (before == null || fit(marker.text(), label) > fit(before.text(), label)) best[marker.id] = marker
        }
        keepOnly(given, best.values.toSet())
        var placed = 0
        each(given) { marker, parent ->
            if (parents[marker.id] != parent.id || marker.text().isBlank()) return null
            placed++
        }
        return if (placed == labels.size) write(given) else null
    }

    /** Cut only between markers, never inside one. */
    fun sentences(text: String): List<String> {
        val inside = ArrayList<IntRange>()
        var depth = 0
        var from = 0
        for (found in token.findAll(text)) {
            if (found.value == "</span>") {
                if (--depth == 0) inside += from..found.range.last
            } else if (depth++ == 0) {
                from = found.range.first
            }
        }
        val parts = ArrayList<String>()
        var start = 0
        for (end in sentenceEnd.findAll(text)) {
            val cut = end.range.last + 1
            if (cut >= text.length || inside.any { end.range.first in it }) continue
            parts += text.substring(start, cut)
            start = cut
        }
        return parts + text.substring(start)
    }

    /** What else looks like HTML in the text is only text. */
    fun toHtml(text: String): String = betweenMarkers(text) {
        it.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }

    private fun fromHtml(text: String): String = entity.replace(text) {
        when (it.groupValues[1]) {
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos", "#39" -> "'"
            "nbsp" -> "\u00A0"
            else -> "&"
        }
    }

    /** The outermost level is a marker of its own, with the id 0. */
    private fun parse(text: String): Marker? {
        val open = arrayListOf(Marker(0))
        var from = 0
        fun words(to: Int) {
            if (to > from) open.last().children += Words(fromHtml(text.substring(from, to)))
        }
        for (found in token.findAll(text)) {
            words(found.range.first)
            from = found.range.last + 1
            if (found.value == "</span>") {
                if (open.size == 1) return null
                open.removeAt(open.lastIndex)
            } else {
                val marker = Marker(found.groupValues[1].toIntOrNull() ?: return null)
                open.last().children += marker
                open += marker
            }
        }
        words(text.length)
        return open.singleOrNull()
    }

    private inline fun each(root: Marker, visit: (marker: Marker, parent: Marker) -> Unit) {
        val left = arrayListOf(root)
        while (left.isNotEmpty()) {
            val parent = left.removeAt(left.lastIndex)
            for (child in parent.children) {
                if (child !is Marker) continue
                visit(child, parent)
                left += child
            }
        }
    }

    /** "the" and "United States" side by side, both of one link, are one link. */
    private fun joinNeighbours(root: Marker) {
        val joined = ArrayList<Item>()
        for (child in root.children) {
            val gap = joined.lastOrNull()?.takeIf { it is Words && it.text.isBlank() }
            val before = (if (gap == null) joined.lastOrNull() else joined.getOrNull(joined.size - 2)) as? Marker
            if (child is Marker && before != null && before.id == child.id) {
                if (gap != null) {
                    joined.removeAt(joined.lastIndex)
                    before.children += gap
                }
                before.children += child.children
            } else {
                joined += child
            }
        }
        root.children.clear()
        root.children += joined
        for (child in root.children) if (child is Marker) joinNeighbours(child)
    }

    /** How well a piece stands for the words the link had: names stay the same, else the longest wins. */
    private fun fit(piece: String, label: String): Int {
        val names = words(label)
        return words(piece).count(names::contains) * 1_000 + piece.count(Char::isLetterOrDigit)
    }

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filterTo(HashSet()) { it.isNotEmpty() }

    private fun keepOnly(root: Marker, kept: Set<Marker>) {
        val children = root.children.toList()
        root.children.clear()
        for (child in children) {
            if (child is Marker) {
                keepOnly(child, kept)
                if (child in kept) root.children += child else root.children += child.children
            } else {
                root.children += child
            }
        }
    }

    private fun write(root: Marker): String = root.children.joinToString("") {
        if (it is Marker) """<span id="m${it.id}">${write(it)}</span>""" else (it as Words).text
    }

    private inline fun betweenMarkers(text: String, change: (String) -> String): String = buildString {
        var from = 0
        for (found in token.findAll(text)) {
            append(change(text.substring(from, found.range.first))).append(found.value)
            from = found.range.last + 1
        }
        append(change(text.substring(from)))
    }
}
