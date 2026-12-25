package de.kjell.zencompanion

import de.kjell.zencompanion.ui.browser.translation.MarkedText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkedTextTests {
    private fun m(id: Int, text: String) = """<span id="m$id">$text</span>"""

    @Test
    fun everythingButMarkersIsTextForTheEngine() {
        val text = "1 < 2 & <b> " + m(1, "A&B " + m(2, "c"))
        assertEquals("1 &lt; 2 &amp; &lt;b&gt; " + m(1, "A&amp;B " + m(2, "c")), MarkedText.toHtml(text))
    }

    @Test
    fun aLinkInPiecesKeepsTheOneThatNamesIt() {
        val source = "neben der ${m(11, "Freiheitsstatue")} von ${m(12, "New York")} für die ${m(13, "Vereinigten Staaten")}."
        val answer = "alongside ${m(12, "the Statue")} ${m(11, "of Liberty")} of ${m(12, "New York")}, " +
            "of ${m(12, "the")} ${m(13, "United States")}."
        assertEquals(
            "alongside the Statue ${m(11, "of Liberty")} of ${m(12, "New York")}, of the ${m(13, "United States")}.",
            MarkedText.inOrder(source, answer),
        )
    }

    @Test
    fun piecesSideBySideAreOneLink() {
        assertEquals(
            "See ${m(1, "the long list")} here",
            MarkedText.inOrder("Siehe ${m(1, "Liste")} hier", "See ${m(1, "the")} ${m(1, "long list")} here"),
        )
    }

    @Test
    fun entitiesInTheAnswerAreText() {
        assertEquals("${m(1, "A & B")} 'c'", MarkedText.inOrder("${m(1, "A & B")} c", "${m(1, "A &amp; B")} &#39;c&#39;"))
    }

    @Test
    fun anEmptyLostOrMovedMarkerIsNoAnswer() {
        assertNull(MarkedText.inOrder("a ${m(1, "b")}", "a ${m(1, "")}"))
        assertNull(MarkedText.inOrder("a ${m(1, "b")}", "a b"))
        assertNull(MarkedText.inOrder("${m(1, "a")} ${m(2, "b")}", m(1, "a ${m(2, "b")}")))
        assertNull(MarkedText.inOrder("a ${m(1, "b")}", "a ${m(1, "b")} ${m(2, "c")}"))
    }

    @Test
    fun sentencesEndOutsideMarkersAndNotAtAbbreviations() {
        val text = "Am 27. Mai kam Dr. Ellis. ${m(1, "Ja. Nein.")} Dann ${m(2, "ging")}. Ende"
        assertEquals(
            listOf("Am 27. Mai kam Dr. Ellis. ", "${m(1, "Ja. Nein.")} Dann ${m(2, "ging")}. ", "Ende"),
            MarkedText.sentences(text),
        )
        assertEquals(listOf("橋です。", "長い。"), MarkedText.sentences("橋です。長い。"))
    }

    @Test
    fun onlyTheSentenceThatFailsIsTranslatedInParts() = runBlocking {
        val asked = ArrayList<String>()
        val answer = MarkedText.translate("Erst ${m(1, "eins")} (gut). Dann ${m(2, "zwei")}.") { text, html ->
            asked += text
            // The model leaves the first link's words out, whenever it sees them in a sentence.
            if (html) text.replace(m(1, "eins"), m(1, "")).uppercase().replace("SPAN ID=\"M", "span id=\"m").replace("/SPAN", "/span")
            else text.uppercase()
        }
        assertEquals("ERST ${m(1, "EINS")} (GUT). DANN ${m(2, "ZWEI")}.", answer)
        assertEquals(6, asked.size)
    }
}
