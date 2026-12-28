package de.kjell.zencompanion

import de.kjell.zencompanion.sync.BookmarkNode
import de.kjell.zencompanion.sync.BookmarkNodeKind
import de.kjell.zencompanion.sync.FxACrypto
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.sync.ardia.ArdiaEditException
import de.kjell.zencompanion.sync.ardia.ArdiaEditor
import de.kjell.zencompanion.sync.ardia.ArdiaFile
import de.kjell.zencompanion.sync.ardia.ArdiaFileException
import de.kjell.zencompanion.sync.ardia.ArdiaJson
import de.kjell.zencompanion.sync.ardia.ArdiaKeys
import de.kjell.zencompanion.sync.ardia.ArdiaOrder
import de.kjell.zencompanion.sync.ardia.ArdiaPhrase
import de.kjell.zencompanion.sync.ardia.ArdiaPhraseException
import de.kjell.zencompanion.sync.ardia.ArdiaReplica
import de.kjell.zencompanion.sync.ardia.ArdiaView
import de.kjell.zencompanion.sync.ardia.field
import de.kjell.zencompanion.sync.ardia.number
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64

/**
 * The golden fixtures in `shared/contract/fixtures/ardia/`: Ardia's own code
 * says what these files mean. The same tests run in `ArdiaContractTests.swift`.
 */
class ArdiaContractTests {
    // MARK: Keys

    @Test
    fun keysMatchArdias() {
        val fixture = FixtureLoader.json("ardia-keys")
        val keys = fixture.getJSONArray("syncs").objects().associate { sync ->
            val phrase = sync.getString("phrase")
            val entropy = ArdiaPhrase.entropy(phrase)
            assertEquals(sync.getString("entropyHex"), FxACrypto.hex(entropy))
            assertEquals(phrase, ArdiaPhrase.words(entropy).joinToString(" "))
            val made = ArdiaKeys(entropy)
            assertEquals(sync.getString("chainTag"), made.chainTag)
            val tags = sync.getJSONObject("scopeTags")
            for (scope in tags.keys()) assertEquals(scope, tags.getString(scope), made.scopeTag(scope))
            sync.getString("id") to made
        }
        for (file in fixture.getJSONArray("files").objects()) {
            val made = keys.getValue(file.getString("sync"))
            val opened = made.open(bytes(file, "file"), made.scopeTag(file.getString("scope")), file.getString("id"))
            assertArrayEquals(bytes(file, "payload"), opened)
        }
        for (file in fixture.getJSONArray("damaged").objects()) {
            val made = keys.getValue(file.getString("sync"))
            assertThrows(ArdiaFileException::class.java) {
                made.open(bytes(file, "file"), made.scopeTag(file.getString("scope")), file.getString("id"))
            }
        }
    }

    @Test
    fun sealedFileOpensOnlyWhereItBelongs() {
        val keys = ArdiaKeys(ByteArray(32) { 7 })
        val payload = """{"v":1}""".toByteArray()
        val file = keys.seal(payload, "scope", "file")
        assertArrayEquals(payload, keys.open(file, "scope", "file"))
        assertThrows(ArdiaFileException::class.java) { keys.open(file, "scope", "other") }
        assertThrows(ArdiaFileException::class.java) { keys.open(file.copyOf(file.size - 1), "scope", "file") }
        assertThrows(ArdiaFileException::class.java) { ArdiaKeys(ByteArray(32) { 8 }).open(file, "scope", "file") }
    }

    @Test
    fun phraseTellsWhatIsWrong() {
        val entropy = ByteArray(32) { it.toByte() }
        val phrase = ArdiaPhrase.words(entropy)
        assertArrayEquals(
            entropy,
            ArdiaPhrase.entropy(phrase.withIndex().joinToString("\n") { "${it.index + 1}. ${it.value.uppercase()}" }),
        )
        assertEquals(2, assertThrows(ArdiaPhraseException.WordCount::class.java) { ArdiaPhrase.entropy("one two") }.count)
        val typo = phrase.toMutableList().also { it[4] = "qqqqq" }
        val unknown = assertThrows(ArdiaPhraseException.UnknownWord::class.java) { ArdiaPhrase.entropy(typo.joinToString(" ")) }
        assertEquals("qqqqq" to 5, unknown.word to unknown.position)
        val swapped = listOf(phrase[1], phrase[0]) + phrase.drop(2)
        assertThrows(ArdiaPhraseException.Checksum::class.java) { ArdiaPhrase.entropy(swapped.joinToString(" ")) }
    }

    // MARK: Merging and reading

    @Test
    fun positionsMatchArdias() {
        for (case in FixtureLoader.cases("ardia-positions").objects()) {
            val input = case.getJSONArray("input")
            val known = List(input.length()) { if (input.isNull(it)) null else input.getString(it) }
            assertEquals("$known", case.getJSONArray("expect").strings(), ArdiaOrder.assignPositions(known))
        }
    }

    @Test
    fun syncedFilesReadLikeInArdia() {
        for (name in listOf("ardia-sync-1", "ardia-sync-2", "ardia-sync-3")) {
            val fixture = FixtureLoader.json(name)
            val files = files(fixture)
            val now = fixture.getDouble("now")
            val atOnce = ArdiaReplica("me")
            files.forEach { (scope, list) -> atOnce.merge(list, scope, now) }
            check(atOnce, fixture.getJSONObject("expect"), name)
            assertEquals("$name storage", atOnce, ArdiaReplica.decode(atOnce.encoded()))

            // File by file, newest first: the folder hands them over in any order.
            val oneByOne = ArdiaReplica("me")
            files.forEach { (scope, list) -> list.reversed().forEach { oneByOne.merge(listOf(it), scope, now) } }
            check(oneByOne, fixture.getJSONObject("expect"), "$name one by one")
        }
    }

    // MARK: Edits

    @Test
    fun editsReadLikeInArdia() {
        val fixture = FixtureLoader.json("ardia-edits")
        val now = fixture.getDouble("now")
        val files = files(fixture)
        val replica = ArdiaReplica("me")
        files.forEach { (scope, list) -> replica.merge(list, scope, now) }
        val editor = ArdiaEditor(replica, now)
        for (edit in fixture.getJSONArray("edits").objects()) {
            val failure = edit.optString("fails")
            if (failure.isNotEmpty()) {
                val error = assertThrows("$edit", ArdiaEditException::class.java) { apply(edit, editor) }
                assertEquals("$edit", failure, error.javaClass.simpleName.replaceFirstChar(Char::lowercase))
            } else {
                val expected = listOf("isNormal", "isNew").firstOrNull(edit::has)?.let(edit::getBoolean)
                assertEquals("$edit", expected, apply(edit, editor))
            }
        }
        val expected = fixture.getJSONObject("expect")
        check(replica, expected, "edited")
        val open = ArdiaView(replica).snapshot(0).spaces.first { it.id == "P1" }.tabs
        assertEquals(fixture.getJSONArray("expectOpen").strings(), open.map(::text))

        // What the edits write reads the same on a device that only has the files.
        val other = ArdiaReplica("other")
        files.forEach { (scope, list) -> other.merge(list, scope, now) }
        for ((scope, state) in replica.scopes) {
            while (true) {
                val batch = state.nextBatch(now) ?: break
                other.merge(listOf(batch.fileId to ArdiaFile.parse(batch.payload("me"))!!), scope, now)
                state.finish(batch, "me")
            }
        }
        check(other, expected, "written files")
    }

    /** What the edit answered, null when it has no answer. */
    private fun apply(edit: JSONObject, editor: ArdiaEditor): Boolean? {
        fun text(key: String): String? = if (edit.isNull(key)) null else edit.getString(key)
        when (edit.getString("edit")) {
            "addTab" -> return editor.addTab(
                text("key")!!, text("url")!!, text("title")!!, text("space")!!, text("folder"), edit.getBoolean("normal"),
            )
            "pinTab" -> editor.pinTab(text("key")!!, text("space")!!)
            "moveTab" -> editor.moveTab(text("key")!!, text("folder"), text("space")!!)
            "renameTab" -> editor.renameTab(text("key")!!, text("name"))
            "deleteTab" -> editor.deleteTab(text("key")!!)
            "addBookmark" -> return editor.addBookmark(text("key")!!, text("url")!!, text("title")!!, text("parent"))
            "moveBookmark" -> editor.moveBookmark(text("id")!!, text("parent")!!, null) { edit.getInt("index") }
            "renameBookmark" -> editor.renameBookmark(text("id")!!, text("title")!!)
            "deleteBookmark" -> editor.deleteBookmark(text("id")!!, text("url"))
            else -> error("unknown edit $edit")
        }
        return null
    }

    @Test
    fun tabsSavedTogetherReadLikeInArdia() {
        val fixture = FixtureLoader.json("ardia-save-tabs")
        val now = fixture.getDouble("now")
        for (case in fixture.getJSONArray("cases").objects()) {
            val input = case.getJSONObject("input")
            val expected = case.getJSONObject("expect")
            val space = input.getString("space")
            val replica = ArdiaReplica("me")
            files(fixture).forEach { (scope, list) -> replica.merge(list, scope, now) }
            val before = replica.scopes["p:$space"]?.live("").orEmpty()
            val editor = ArdiaEditor(replica, now)
            val save = FixtureLoader.tabsToSave(input.getJSONObject("save"))
            val folder = if (input.isNull("folder")) null else input.getString("folder")

            // The second try after a lost answer changes nothing.
            for (attempt in 1..2) {
                val label = "${case.getString("id")} $attempt"
                assertEquals(
                    label, expected.getBoolean("isNormal"), editor.saveTabs(save, space, folder, input.getBoolean("normal")),
                )
                val changed = replica.scopes["p:$space"]?.live("").orEmpty().filter { before[it.key] != it.value }
                assertEquals(label, ArdiaJson.read(expected.getJSONObject("records")), changed)
                val shown = ArdiaView(replica).snapshot(0).spaces.first { it.id == space }
                assertEquals(label, expected.getJSONArray("rows").strings(), shown.pinned.map(::text))
                assertEquals(label, expected.getJSONArray("open").strings(), shown.tabs.map(::text))
            }
        }
    }

    // MARK: The fixtures' text form

    private fun check(replica: ArdiaReplica, expected: JSONObject, label: String) {
        val view = ArdiaView(replica)
        val snapshot = view.snapshot(0)
        assertEquals(label, expected.getJSONArray("order").strings(), snapshot.spaces.map { it.id })
        val main = view.dataOwners.firstOrNull()?.id
        val tree = view.bookmarks()
        val spaces = expected.getJSONObject("spaces")
        for (id in spaces.keys()) {
            val value = spaces.getJSONObject(id)
            val at = "$label $id"
            val space = snapshot.spaces.first { it.id == id }
            assertEquals(at, value.getString("name"), space.name)
            assertEquals(at, value.getJSONArray("tiles").strings(), snapshot.essentials[id]?.map(::text))
            assertEquals(at, value.getJSONArray("rows").strings(), space.pinned.map(::text))
            val owner = value.getString("dataOwner")
            assertEquals(at, owner, view.dataOwner(id))
            val prefix = if (owner == main) "" else "$owner/"
            val roots = if (owner == main) tree else tree.firstOrNull { it.id == prefix }?.children.orEmpty()
            if (roots.isEmpty()) {
                assertEquals(at, "", value.getString("bar") + value.getString("other"))
            } else {
                assertEquals(at, value.getString("bar"), text(roots[0].children, prefix))
                assertEquals(at, value.getString("other"), text(roots[1].children, prefix))
            }
            val visits = view.scope(owner).live("h:").map { (url, visit) -> "$url ${visit.field("at").number?.toLong()}" }
            val history = value.getJSONArray("history")
            val expectedVisits = List(history.length()) { history.getJSONArray(it).run { "${getString(0)} ${getLong(1)}" } }
            assertEquals(at, expectedVisits.sorted(), visits.sorted())
        }
    }

    private fun text(tab: ZenSpaces.ZenTab): String =
        "${tab.id}|${tab.staticLabel ?: tab.title}|${tab.url}|${tab.icon ?: "-"}"

    private fun text(folder: ZenSpaces.ZenFolder): String =
        "${folder.id}[${folder.name}:" + (folder.tabs.map(::text) + folder.subfolders.orEmpty().map(::text)).joinToString(",") + "]"

    private fun text(item: ZenSpaces.ZenItem): String = when (item) {
        is ZenSpaces.ZenItem.Tab -> text(item.tab)
        is ZenSpaces.ZenItem.Folder -> text(item.folder)
        else -> "split"
    }

    private fun text(nodes: List<BookmarkNode>, prefix: String): String = nodes.joinToString(",") { node ->
        "${node.id.removePrefix(prefix)}=${node.title}" +
            if (node.kind == BookmarkNodeKind.FOLDER) "{${text(node.children, prefix)}}" else ":${node.url}"
    }

    private fun files(fixture: JSONObject): Map<String, List<Pair<String, ArdiaFile>>> {
        val scopes = fixture.getJSONObject("files")
        return scopes.keys().asSequence().associateWith { scope ->
            scopes.getJSONArray(scope).objects().mapNotNull { file ->
                ArdiaFile.parse(file.getString("payload").toByteArray())?.let { file.getString("id") to it }
            }
        }
    }

    private fun bytes(file: JSONObject, key: String): ByteArray = Base64.getDecoder().decode(file.getString(key))

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

    private fun JSONArray.strings(): List<String> = List(length()) { getString(it) }
}
