package de.kjell.zencompanion

import de.kjell.zencompanion.data.AccountStore
import de.kjell.zencompanion.sync.DesktopBrowser
import de.kjell.zencompanion.sync.FxACrypto
import de.kjell.zencompanion.sync.SyncError
import de.kjell.zencompanion.sync.ZenSpaces
import de.kjell.zencompanion.sync.ardia.ArdiaAccount
import de.kjell.zencompanion.sync.ardia.ArdiaDirectory
import de.kjell.zencompanion.sync.ardia.ArdiaEngine
import de.kjell.zencompanion.sync.ardia.ArdiaFile
import de.kjell.zencompanion.sync.ardia.ArdiaKeys
import de.kjell.zencompanion.sync.ardia.ArdiaPhrase
import de.kjell.zencompanion.sync.ardia.ArdiaPhraseException
import de.kjell.zencompanion.sync.ardia.ArdiaReplica
import de.kjell.zencompanion.sync.ardia.ArdiaSyncException
import de.kjell.zencompanion.sync.ardia.ArdiaStorage
import de.kjell.zencompanion.sync.ardia.ArdiaView
import de.kjell.zencompanion.sync.ardia.FileDirectory
import de.kjell.zencompanion.sync.ardia.ardia
import de.kjell.zencompanion.ui.desktopsync.ArdiaJoining
import de.kjell.zencompanion.ui.desktopsync.ArdiaPhraseProblem
import de.kjell.zencompanion.ui.desktopsync.ArdiaSetupViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** A computer that syncs through [folder], written with the same file format. */
internal class FakeArdiaDesktop(val folder: File, private val entropy: ByteArray) {
    private val keys = ArdiaKeys(entropy)
    private val replica = ArdiaReplica("mac")
    private val now = 1_780_000_000_000.0
    val chain: File get() = File(folder, keys.chainTag)

    fun put(scope: String, key: String, value: Any?) = replica.put(value, key, scope, now)

    fun write() {
        for ((scope, state) in replica.scopes) {
            while (true) {
                val batch = state.nextBatch(now) ?: break
                val tag = keys.scopeTag(scope)
                val file = File(File(chain, tag).also { it.mkdirs() }, "${batch.fileId}.nns")
                file.writeBytes(keys.seal(batch.payload("mac"), tag, batch.fileId))
                state.finish(batch, "mac")
            }
        }
    }

    fun setUp() {
        put(ArdiaReplica.APP, "prof:P1", mapOf("n" to "Home", "d" to true))
        put(ArdiaReplica.APP, "dev:mac", mapOf("n" to "Mac", "k" to "mac", "f" to listOf("send"), "s" to "20260528"))
        put("p:P1", "pin:t:t1", mapOf("u" to "https://a.example/", "ti" to "A", "g" to null, "pos" to "V"))
        put("p:P1", "pinrow:t1", 1.0)
        write()
    }

    /** Reads everything the folder holds, as another device would. */
    fun read(): ArdiaView {
        val out = ArdiaReplica("reader")
        fun merge(scope: String) {
            val tag = keys.scopeTag(scope)
            val files = File(chain, tag).listFiles().orEmpty().map { file ->
                val id = file.name.removeSuffix(".nns")
                id to ArdiaFile.parse(keys.open(file.readBytes(), tag, id))!!
            }
            out.merge(files, scope, now)
        }
        merge(ArdiaReplica.APP)
        merge("p:P1")
        return ArdiaView(out)
    }
}

class ArdiaEngineTests {
    @get:Rule
    val temp = TemporaryFolder()

    @get:Rule
    val main = MainDispatcherRule()

    private val entropy = ByteArray(32) { it.toByte() }
    private val account = ArdiaAccount("sign-in", entropy)
    private lateinit var desktop: FakeArdiaDesktop
    private lateinit var storage: File
    private var isReachable = true

    private fun engine() = ArdiaEngine(
        root = storage,
        open = { address ->
            val folder = FileDirectory(File(address))
            object : ArdiaDirectory by folder {
                override fun list() = if (isReachable) folder.list() else throw IOException()
            }
        },
        now = { 1_780_000_000_000.0 },
    )

    @Before
    fun setUp() {
        storage = temp.newFolder("storage")
        desktop = FakeArdiaDesktop(temp.newFolder("Ardia Sync"), entropy)
        desktop.setUp()
    }

    private inline fun <reified E : Exception> assertFails(block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            assertTrue("$error", error is E)
            return
        }
        fail("expected ${E::class.simpleName}")
    }

    private fun urls(replica: ArdiaReplica) = ArdiaView(replica).snapshot(0).allTabUrls()

    private fun ZenSpaces.ZenSnapshot.allTabUrls(): List<String> =
        spaces.flatMap { it.pinned }.filterIsInstance<ZenSpaces.ZenItem.Tab>().map { it.tab.url }

    // MARK: Joining

    @Test
    fun joinReadsTheFolderAndStaysUnlisted() = runBlocking {
        val outcome = engine().join(account, desktop.folder.path, "Phone")
        assertEquals(listOf("https://a.example/"), urls(outcome.replica))
        assertEquals(0, outcome.waiting)
        assertEquals(listOf("mac"), desktop.read().replica.scopes.getValue("app").live("dev:").keys.toList())
    }

    @Test
    fun joinFindsTheSyncAroundAndInsideTheChosenFolder() = runBlocking {
        for (folder in listOf(desktop.folder.parentFile!!, desktop.chain)) {
            val outcome = engine().join(ArdiaAccount(folder.name, entropy), folder.path, "Phone")
            assertEquals(1, ArdiaView(outcome.replica).profiles.size)
        }
    }

    @Test
    fun joinTellsAWrongFolderFromWrongWordsAndKeepsNothing() = runBlocking {
        assertFails<ArdiaSyncException.NotASyncFolder> { engine().join(account, temp.newFolder("empty").path, "Phone") }
        assertFails<ArdiaSyncException.OtherPhrase> {
            engine().join(ArdiaAccount("other", ByteArray(32)), desktop.folder.path, "Phone")
        }
        assertFails<ArdiaSyncException.FolderUnavailable> { engine().join(account, "${desktop.folder.path}-gone", "Phone") }
        assertTrue(storage.walk().none { it.isFile })
    }

    // MARK: Syncing

    @Test
    fun syncListsThePhoneAndTakesNewFiles() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        engine.sync(account, "Phone")
        assertEquals(listOf("mac"), ArdiaView(engine.sync(account, "Phone").replica).sendTargets().map { it.id })
        assertEquals(2, desktop.read().replica.scopes.getValue("app").live("dev:").size)

        val files = desktop.chain.walk().count { it.isFile }
        engine.sync(account, "Phone")
        assertEquals("a sync without changes writes nothing", files, desktop.chain.walk().count { it.isFile })

        desktop.put("p:P1", "pin:t:t2", mapOf("u" to "https://b.example/", "ti" to "B", "g" to null, "pos" to "W"))
        desktop.put("p:P1", "pinrow:t2", 1.0)
        desktop.write()
        assertEquals(listOf("https://a.example/", "https://b.example/"), urls(engine.sync(account, "Phone").replica))
    }

    @Test
    fun halfCopiedFileIsReadLater() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        desktop.put("p:P1", "pin:t:t1", null)
        desktop.write()
        val newest = desktop.chain.walk().filter { it.isFile }.first(::isDeletion)
        val whole = newest.readBytes()
        newest.writeBytes(whole.copyOf(whole.size / 2))
        assertEquals(1, urls(engine.sync(account, "Phone").replica).size)
        newest.writeBytes(whole)
        assertEquals(0, urls(engine.sync(account, "Phone").replica).size)
    }

    private fun isDeletion(file: File): Boolean {
        val keys = ArdiaKeys(entropy)
        val payload = keys.open(file.readBytes(), file.parentFile!!.name, file.name.removeSuffix(".nns"))
        return JSONObject(String(payload)).getJSONArray("ops").let { ops ->
            (0 until ops.length()).any { ops.getJSONObject(it).isNull("v") }
        }
    }

    // MARK: Editing

    @Test
    fun editReachesTheDesktop() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        engine.edit(account) { it.addTab("new", "https://n.example/", "New", "P1", null, false) }
        assertEquals(listOf("https://a.example/", "https://n.example/"), urls(desktop.read().replica))
    }

    @Test
    fun editWaitsForTheFolderAcrossARestart() = runBlocking {
        engine().run {
            join(account, desktop.folder.path, "Phone")
            isReachable = false
            val (_, replica) = edit(account) { it.renameTab("t1", "Mine") }
            assertEquals("Mine", ArdiaView(replica).name("t1"))
        }
        assertFails<ArdiaSyncException.FolderUnavailable> { engine().sync(account, "Phone") }
        assertNull(desktop.read().name("t1"))
        isReachable = true
        engine().sync(account, "Phone")
        assertEquals("Mine", desktop.read().name("t1"))
    }

    private fun ArdiaView.name(key: String): String? =
        (replica.scopes.getValue("p:P1").value("pin:t:$key") as Map<*, *>)["t"] as String?

    /** It shows up at the top of the Ardia Bookmarks page, not in a folder. */
    @Test
    fun bookmarkWithoutAFolderGoesIntoTheBar() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        for ((key, parent) in listOf("b1" to null, "b2" to "mobile")) {
            engine.edit(account) { it.addBookmark(key, "https://$key.example/", key, parent) }
        }
        val roots = desktop.read().bookmarks()
        assertEquals(listOf("b1", "b2"), roots.first { it.id == "toolbar" }.children.map { it.id })
        assertEquals(0, roots.first { it.id == "unfiled" }.children.size)
    }

    @Test
    fun tabsGoBothWays() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        val me = engine.sync(account, "Phone").replica.device
        engine.edit(account) { it.send("https://s.example/", "S", "mac") }
        val sent = desktop.read().replica.scopes.getValue("p:P1").live("send:").values.single() as Map<*, *>
        assertEquals("mac", sent["to"])

        desktop.put("p:P1", "send:x", mapOf("u" to "https://r.example/", "t" to "R", "to" to me, "from" to "mac", "at" to 1_780_000_000_000.0))
        desktop.write()
        val arrivals = ArdiaView(engine.sync(account, "Phone").replica).arrivals()
        assertEquals(listOf("https://r.example/"), arrivals.map { it.url })
        val (_, after) = engine.edit(account) { editor -> arrivals.forEach(editor::acknowledge) }
        assertTrue(ArdiaView(after).arrivals().isEmpty())
    }

    // MARK: Leaving

    @Test
    fun leavingTakesThePhoneOffTheListAndDeletesTheCopy() = runBlocking {
        val engine = engine()
        engine.join(account, desktop.folder.path, "Phone")
        engine.sync(account, "Phone")
        assertEquals(desktop.folder.path, engine.leave(account))
        assertEquals(listOf("mac"), desktop.read().replica.scopes.getValue("app").live("dev:").keys.toList())
        assertTrue(storage.walk().none { it.isFile })
        assertFails<SyncError.NotSignedIn> { engine.sync(account, "Phone") }
    }

    @Test
    fun launchRemovesOnlyWhatASignOutLeftBehind() = runBlocking {
        val engine = engine()
        val other = ArdiaAccount("other", entropy)
        for (each in listOf(account, other)) engine.join(each, desktop.folder.path, "Phone")
        ArdiaStorage(storage, other.uid).markEnded()
        assertEquals("the folder is still in use", emptyList<String>(), engine().clearLeftovers())
        assertNotNull(ArdiaStorage(storage, account.uid).loadReplica())
        assertNull(ArdiaStorage(storage, other.uid).loadReplica())
        ArdiaStorage(storage, account.uid).markEnded()
        assertEquals(listOf(desktop.folder.path), engine().clearLeftovers())
    }

    // MARK: The account

    @Test
    fun accountKeepsItsBrowser() {
        val saved = AccountStore.AccountSnapshot(
            "", "u", "", "", browser = DesktopBrowser.ARDIA, ardiaEntropyHex = FxACrypto.hex(entropy),
        )
        val loaded = AccountStore.AccountSnapshot.fromJSON(JSONObject(saved.toJSON().toString()))
        assertEquals(DesktopBrowser.ARDIA, loaded?.browser)
        assertTrue(entropy.contentEquals(loaded?.ardia?.entropy))

        val old = JSONObject("""{"email":"a@b.c","uid":"u","sessionTokenHex":"aa","kBHex":"bb"}""")
        val zen = AccountStore.AccountSnapshot.fromJSON(old)
        assertEquals(DesktopBrowser.ZEN, zen?.browser)
        assertNull(zen?.ardia)
        assertNull(AccountStore.AccountSnapshot.fromJSON(old.put("browser", "later")))
    }

    // MARK: Setting up

    private inner class Joining(private val engine: ArdiaEngine) : ArdiaJoining {
        var abandoned = 0
        var kept = mutableListOf<String>()
        override fun keepAccess(folder: String): Boolean = kept.add(folder)
        override fun giveBackAccess(folder: String) {
            kept.remove(folder)
        }
        override suspend fun folderName(folder: String) = File(folder).name
        override suspend fun join(account: ArdiaAccount, folder: String) = engine.join(account, folder, "Phone")
        override suspend fun sync(account: ArdiaAccount) = engine.sync(account, "Phone", announces = false)
        override suspend fun abandon(account: ArdiaAccount) {
            abandoned++
            engine.abandon(account)
        }
    }

    private suspend fun awaitIdle(model: ArdiaSetupViewModel) {
        withTimeout(5_000) { model.state.first { !it.isConnecting } }
    }

    @Test
    fun setupConnects() = runBlocking {
        val joining = Joining(engine())
        val model = ArdiaSetupViewModel(joining, pause = {})
        assertFalse(model.state.value.canConnect)
        model.picked(desktop.folder.path)
        assertEquals("Ardia Sync", model.state.value.folderName)
        model.setPhrase(ArdiaPhrase.words(entropy).joinToString(" "))
        var connected: AccountStore.AccountSnapshot? = null
        model.connect { connected = it }
        awaitIdle(model)
        assertNotNull(connected)
        assertEquals(DesktopBrowser.ARDIA, connected?.browser)
        assertEquals("", model.state.value.phrase)
        model.close()
        assertEquals("the sign-in keeps the folder", listOf(desktop.folder.path), joining.kept)
        assertEquals(0, joining.abandoned)
    }

    @Test
    fun setupExplainsWhatIsWrong() = runBlocking {
        val joining = Joining(engine())
        val model = ArdiaSetupViewModel(joining, mostTries = 2, pause = {})
        model.picked(temp.newFolder("other").path)
        model.setPhrase("one two")
        model.connect { fail() }
        assertEquals(ArdiaPhraseProblem.WordCount(2), model.state.value.phraseProblem)

        model.setPhrase(ArdiaPhrase.words(entropy).joinToString(" "))
        model.connect { fail() }
        awaitIdle(model)
        assertEquals(R.string.ardia_error_not_a_sync_folder, model.state.value.errorRes)

        // The folder is there, its files are not yet.
        val arriving = temp.newFolder("arriving")
        File(arriving, desktop.chain.name).mkdirs()
        model.picked(arriving.path)
        assertEquals(listOf(arriving.path), joining.kept)
        model.connect { fail() }
        awaitIdle(model)
        assertEquals(R.string.ardia_error_still_downloading, model.state.value.errorRes)

        model.picked(desktop.folder.path)
        model.connect { throw SyncError.StorageUnavailable }
        awaitIdle(model)
        assertEquals(R.string.error_storage_unavailable, model.state.value.errorRes)
        assertEquals(3, joining.abandoned)
        assertTrue(storage.walk().none { it.isFile })
        model.close()
        assertTrue(joining.kept.isEmpty())
    }

    @Test
    fun phraseExceptionsAreNotShownRaw() {
        // Every Ardia failure has a sentence of its own.
        for (error in listOf(ArdiaSyncException.OtherPhrase(), ArdiaSyncException.StillDownloading(), ArdiaSyncException.FolderUnavailable())) {
            assertFalse(de.kjell.zencompanion.util.FriendlyError.messageRes(error) == R.string.error_generic)
        }
        assertTrue(runCatching { ArdiaPhrase.entropy("") }.exceptionOrNull() is ArdiaPhraseException.WordCount)
    }
}
