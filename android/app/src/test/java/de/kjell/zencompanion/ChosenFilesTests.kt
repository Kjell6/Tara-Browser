package de.kjell.zencompanion

import de.kjell.zencompanion.engine.acceptedTypes
import de.kjell.zencompanion.engine.chosenFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChosenFilesTests {
    @Test
    fun `a file keeps the name the reader knows`() {
        assertEquals("Bücher (1).txt", chosenFileName("Bücher (1).txt"))
    }

    @Test
    fun `a name cannot lead out of its folder`() {
        assertEquals("cookies.sqlite", chosenFileName("../../files/cookies.sqlite"))
        assertEquals("file", chosenFileName(".."))
        assertEquals("file", chosenFileName("a/"))
    }

    @Test
    fun `endings count as much as kinds`() {
        val known = mapOf("pdf" to "application/pdf")
        assertEquals(listOf("application/pdf", "image/*"), acceptedTypes(listOf(".PDF", "image/*", " "), known::get))
        assertEquals(emptyList<String>(), acceptedTypes(listOf("image/*", ".zen"), known::get))
    }

    @Test
    fun `a file without a name still gets one`() {
        assertEquals("file", chosenFileName(null))
        assertEquals("file", chosenFileName(" \n"))
    }

    @Test
    fun `a name too long for the disk keeps its ending`() {
        val name = chosenFileName("ü".repeat(300) + ".pdf")
        assertTrue(name.endsWith("ü.pdf"))
        assertTrue(name.toByteArray().size <= 200)
    }
}
