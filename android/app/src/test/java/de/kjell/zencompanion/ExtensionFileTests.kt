package de.kjell.zencompanion

import de.kjell.zencompanion.engine.ExtensionFile
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtensionFileTests {
    @get:Rule
    val folder = TemporaryFolder()

    private fun packed(vararg files: Pair<String, String>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }

    private fun prepared(vararg files: Pair<String, String>) = ExtensionFile.prepare(packed(*files), folder.newFolder())

    private fun read(file: File, name: String) =
        ZipFile(file).use { zip -> zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }.decodeToString() }

    private fun settings(file: File) =
        JSONObject(read(file, "manifest.json")).getJSONObject("browser_specific_settings").getJSONObject("gecko")

    private fun idOf(file: File) = settings(file).getString("id")

    @Test
    fun `one without an id gets the same one each time`() {
        val first = prepared("manifest.json" to """{"name":"Mine","version":"1"}""", "c.js" to "one")
        val second = prepared("manifest.json" to """{"name":"Mine","version":"2"}""", "c.js" to "two")
        assertTrue(idOf(first), Regex("[0-9a-f]{32}@file\\.tara-browser").matches(idOf(first)))
        assertEquals(idOf(first), idOf(second))
        assertEquals("2", JSONObject(read(second, "manifest.json")).getString("version"))
        assertEquals("two", read(second, "c.js"))
        assertNotEquals(idOf(first), idOf(prepared("manifest.json" to """{"name":"Other"}""")))
    }

    @Test
    fun `a name that stands in the language files counts, not its placeholder`() {
        fun named(name: String) = prepared(
            "manifest.json" to """{"name":"__MSG_appName__","default_locale":"en"}""",
            "_locales/en/messages.json" to """{"appname":{"message":"$name"}}""",
        )
        assertEquals(idOf(named("Mine")), idOf(prepared("manifest.json" to """{"name":"Mine"}""")))
        assertNotEquals(idOf(named("Mine")), idOf(named("Other")))
    }

    @Test
    fun `a language is found however it is written`() {
        val file = prepared(
            "manifest.json" to """{"name":"My __MSG_name__","default_locale":"en_US"}""",
            "_locales/en-us/messages.json" to """{"name":{"message":"Test $1"}}""",
        )
        assertEquals(idOf(prepared("manifest.json" to """{"name":"My Test $1"}""")), idOf(file))
    }

    @Test
    fun `an id the engine would not read moves to where it does`() {
        val file = prepared("manifest.json" to """{"manifest_version":3,"name":"Mine","applications":{"gecko":{"id":"me@example.com"}}}""")
        assertEquals("me@example.com", idOf(file))
        val other = prepared(
            "manifest.json" to """{"name":"Mine","browser_specific_settings":{"gecko_android":{}},"applications":{"gecko":{"strict_min_version":"120.0"}}}""",
        )
        assertEquals("120.0", settings(other).getString("strict_min_version"))
    }

    @Test
    fun `one with an id stays as it is, in either place`() {
        for (key in listOf("browser_specific_settings", "applications")) {
            val file = packed("manifest.json" to """{"name":"Mine","$key":{"gecko":{"id":"me@example.com"}}}""")
            assertEquals(file, ExtensionFile.prepare(file, folder.newFolder()))
        }
    }

    @Test
    fun `a new id keeps the other settings for the engine`() {
        for (key in listOf("browser_specific_settings", "applications")) {
            val file = prepared("manifest.json" to """{"name":"Mine","$key":{"gecko":{"strict_min_version":"120.0"}}}""")
            assertEquals("120.0", settings(file).getString("strict_min_version"))
            assertTrue(idOf(file).isNotEmpty())
        }
    }

    @Test
    fun `a signed one is never touched`() {
        for (signature in listOf("META-INF/mozilla.rsa", "META-INF/cose.sig")) {
            val file = packed("manifest.json" to """{"name":"Signed"}""", signature to "x")
            assertEquals(file, ExtensionFile.prepare(file, folder.newFolder()))
        }
    }

    @Test
    fun `one packed with its folder is unpacked from it`() {
        val file = prepared(
            "mine/manifest.json" to """{"name":"Mine","applications":{"gecko":{"id":"me@example.com"}}}""",
            "mine/js/c.js" to "one",
            "__MACOSX/mine/._c.js" to "x",
            ".DS_Store" to "x",
        )
        assertEquals("one", read(file, "js/c.js"))
        ZipFile(file).use { zip -> assertEquals(setOf("manifest.json", "js/c.js"), zip.entries().asSequence().map { it.name }.toSet()) }
    }

    @Test
    fun `a signed one in a folder comes out unchanged`() {
        val manifest = """{ "name" : "Signed" }"""
        val file = prepared("a/manifest.json" to manifest, "a/META-INF/mozilla.rsa" to "x")
        assertEquals(manifest, read(file, "manifest.json"))
        assertEquals("x", read(file, "META-INF/mozilla.rsa"))
    }

    @Test
    fun `what is no extension goes to the engine as it is`() {
        val broken = folder.newFile().apply { writeText("not a zip") }
        val others = listOf(
            broken,
            packed("readme.txt" to "x"),
            packed("a/manifest.json" to "{}", "b/manifest.json" to "{}"),
            packed("manifest.json" to "not json"),
        )
        for (file in others) assertEquals(file, ExtensionFile.prepare(file, folder.newFolder()))
    }
}
