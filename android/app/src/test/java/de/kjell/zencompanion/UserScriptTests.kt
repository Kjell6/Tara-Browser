package de.kjell.zencompanion

import de.kjell.zencompanion.engine.InvalidUserScript
import de.kjell.zencompanion.engine.UserScript
import de.kjell.zencompanion.engine.UserScriptFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The same cases as `ExtensionTests.swift`, "Standalone userscripts". */
class UserScriptTests {
    @get:Rule
    val folder = TemporaryFolder()

    private fun script(vararg rules: String, code: String = "void 0") = UserScript(
        source = (listOf("// ==UserScript==") + rules.map { "// $it" } + "// ==/UserScript==" + code).joinToString("\n"),
    )

    private fun assertRefused(text: Int, script: UserScript) =
        assertEquals(text, assertThrows(InvalidUserScript::class.java) { script.scope() }.text)

    @Test
    fun aRestrictionNobodyUnderstandsRefusesTheScript() {
        val everywhere = "@match *://*/*"
        assertRefused(R.string.userscript_error_requires, script(everywhere, "@grant GM_xmlhttpRequest"))
        assertRefused(R.string.userscript_error_requires, script(everywhere, "@require https://example.com/a.js"))
        assertRefused(R.string.userscript_error_requires, script(everywhere, "@resource foo https://example.com"))
        assertRefused(R.string.userscript_error_rule, script(everywhere, "@exclude /private/"))
        assertRefused(R.string.userscript_error_rule, script("@match https://*.example.com:123/*"))
        assertRefused(R.string.userscript_error_rule, script("@match file:///*"))
        assertRefused(R.string.userscript_error_rule, script("@match https://example.com/" + "é".repeat(510)))
        assertRefused(R.string.userscript_error_rule, script("@match"))
        assertRefused(R.string.userscript_error_run_at, script(everywhere, "@run-at context-menu"))
        assertRefused(R.string.userscript_error_many_rules, script(*Array(129) { "@match https://$it.example.com/*" }))
    }

    @Test
    fun aBrokenHeaderNeverFallsBackToTheWebsite() {
        fun refused(source: String, text: Int = R.string.userscript_error_header) =
            assertRefused(text, UserScript(source = source, site = "example.com"))
        refused("// ==UserScript==\nvoid 0")
        refused("// ==UserScript==\n// ==/UserScript==\n \n")
        refused("/* ==UserScript==\n// ==/UserScript==\nvoid 0")
        refused("// ==UserScript==\n@match *://*/*\n// ==/UserScript==\nvoid 0", R.string.userscript_error_header_line)
        refused(" \n", R.string.userscript_error_empty)
        refused("void 0\u0000", R.string.userscript_error_file)
        refused("é".repeat(UserScript.MAX_BYTES / 2) + "a", R.string.userscript_error_file)
    }

    @Test
    fun withoutAHeaderItNeedsOneWebsite() {
        for (site in listOf("", " ", "*", "*.example.com", "https://example.com/")) {
            assertRefused(R.string.userscript_error_site, UserScript(source = "void 0", site = site))
        }
        val scope = UserScript(source = "void 0", site = " Example.com ").scope()
        assertEquals(listOf("*://example.com/*"), scope.matches)
        assertEquals("*://example.com/*", scope.title)
        assertEquals(UserScript.RunAt.IDLE, scope.runAt)
    }

    @Test
    fun theHeaderSaysWhereAndWhen() {
        val spaced = script("@match *://*/*").source.replace("@match", "\n// @match")
        assertEquals(listOf("*://*/*"), UserScript(source = spaced).scope().matches)
        val scope = script(
            "@name        Mark docs",
            "@name:de Andere",
            "@match https://*.example.com/docs/*",
            "@include http://example.org/a?b=*",
            "@match https://*.example.com/docs/*",
            "@exclude https://*.example.com/docs/private*",
            "@run-at document-start",
            "@grant none",
        ).copy(site = "elsewhere.com").scope()
        assertEquals("Mark docs", scope.title)
        assertEquals(listOf("https://*.example.com/docs/*", "http://example.org/a?b=*"), scope.matches)
        assertEquals(listOf("https://*.example.com/docs/private*"), scope.exclusions)
        assertEquals(UserScript.RunAt.START, scope.runAt)
        assertEquals("Mine", script("@name A", "@match *://*/*").copy(name = " Mine ").scope().title)
        assertEquals(1, UserScript(source = "\uFEFF// ==UserScript==\r\n// @match *://*/*\r\n// ==/UserScript==\r\nvoid 0").scope().matches.size)
    }

    @Test
    fun aFileThatIsNoTextIsRefused() {
        assertEquals("é", UserScript.textOf("é".toByteArray()))
        assertThrows(InvalidUserScript::class.java) { UserScript.textOf(byteArrayOf(0xC3.toByte())) }
        assertThrows(InvalidUserScript::class.java) { UserScript.textOf(ByteArray(UserScript.MAX_BYTES + 1) { 32 }) }
    }

    @Test
    fun savedScriptsComeBackAndAnUnreadableFileStays() {
        val place = folder.root.resolve("userscripts.json")
        val file = UserScriptFile(place)
        assertTrue(file.read()!!.isEmpty())
        val scripts = listOf(
            script("@match *://*/*").copy(name = "Ünï"),
            UserScript(source = "void 0", site = "example.com", enabled = false),
        )
        file.write(scripts)
        file.write(scripts)
        assertEquals(scripts, UserScriptFile(place).read())
        assertEquals(listOf(place), folder.root.listFiles()!!.toList())
        place.writeText("invalid")
        assertNull(file.read())
        assertEquals("invalid", place.readText())
    }
}
