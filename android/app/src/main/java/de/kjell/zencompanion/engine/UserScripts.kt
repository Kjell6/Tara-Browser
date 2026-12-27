package de.kjell.zencompanion.engine

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import de.kjell.zencompanion.R
import de.kjell.zencompanion.util.moveOver
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Why a script cannot be used, in words for the reader. */
class InvalidUserScript(@StringRes val text: Int, vararg val values: String) : Exception()

/** iOS port: `UserScript` in `Browser/Extensions/UserScripts.swift`. Texts and rules are the same. */
data class UserScript(
    val id: String = UUID.randomUUID().toString(),
    val source: String = "",
    /** The reader's own name for it; the one in the header counts when this is empty. */
    val name: String = "",
    /** The website it is for, when its header names none. */
    val site: String = "",
    val enabled: Boolean = true,
) {
    enum class RunAt(val wire: String) { START("start"), END("end"), IDLE("idle") }

    data class Scope(
        val title: String,
        val matches: List<String>,
        val exclusions: List<String>,
        val runAt: RunAt,
    )

    val hasHeader: Boolean get() = HEADER in source

    /**
     * Where the script runs. A header is authoritative: a restriction in it
     * that is not understood never falls back to a broader scope.
     */
    private val parsed by lazy { parseScope() }

    fun scope(): Scope = parsed

    private fun parseScope(): Scope {
        if (source.toByteArray().size > MAX_BYTES || '\u0000' in source) throw InvalidUserScript(R.string.userscript_error_file)
        val lines = source.split(LINE_END).map { line -> line.trim { it == '\uFEFF' || it.isWhitespace() } }
        if (lines.all(String::isEmpty)) throw InvalidUserScript(R.string.userscript_error_empty)
        var title = ""
        val matches = mutableListOf<String>()
        val exclusions = mutableListOf<String>()
        var runAt = RunAt.IDLE
        val begin = lines.indexOfFirst { HEADER in it }
        if (begin >= 0) {
            val end = lines.indexOfFirst { it.startsWith("//") && HEADER_END in it }
            val isComplete = lines[begin].startsWith("//") && end > begin &&
                lines.drop(end + 1).any(String::isNotEmpty) && lines.count { HEADER in it } == 1
            if (!isComplete) throw InvalidUserScript(R.string.userscript_error_header)
            for (line in lines.subList(begin + 1, end)) {
                if (line.isEmpty()) continue
                if (!line.startsWith("//")) throw InvalidUserScript(R.string.userscript_error_header_line)
                val parts = line.drop(2).trim().split(SPACES, limit = 2)
                val value = parts.getOrElse(1) { "" }
                when (val key = parts[0]) {
                    "@name" -> title = value
                    "@match", "@include" -> matches += value
                    "@exclude", "@exclude-match" -> exclusions += value
                    "@run-at" -> runAt = when (value) {
                        "document-start" -> RunAt.START
                        "document-end" -> RunAt.END
                        "document-idle" -> RunAt.IDLE
                        else -> throw InvalidUserScript(R.string.userscript_error_run_at, value)
                    }
                    in UNSUPPORTED -> if (key != "@grant" || value != "none") {
                        throw InvalidUserScript(R.string.userscript_error_requires, key, value)
                    }
                }
            }
        }
        if (matches.isEmpty()) {
            val domain = site.trim().lowercase()
            if (domain.isEmpty() || '*' in domain || '/' in domain) throw InvalidUserScript(R.string.userscript_error_site)
            matches += "*://$domain/*"
        }
        if (matches.size + exclusions.size > MAX_RULES) throw InvalidUserScript(R.string.userscript_error_many_rules)
        for (pattern in matches + exclusions) {
            if (pattern.toByteArray().size > MAX_RULE_LENGTH || !PATTERN.matches(pattern)) {
                throw InvalidUserScript(R.string.userscript_error_rule, pattern)
            }
        }
        return Scope(name.trim().ifEmpty { title }.ifEmpty { matches[0] }, matches.distinct(), exclusions.distinct(), runAt)
    }

    companion object {
        const val MAX_BYTES = 512 * 1024
        private const val MAX_RULES = 128
        private const val MAX_RULE_LENGTH = 1024
        private const val HEADER = "==UserScript=="
        private const val HEADER_END = "==/UserScript=="
        private val LINE_END = Regex("\\R")
        private val SPACES = Regex("\\s+")
        private val UNSUPPORTED =
            setOf("@grant", "@require", "@resource", "@connect", "@sandbox", "@inject-into", "@unwrap", "@run-in")
        private val PATTERN =
            Regex("""(?:https?|\*)://(?:\*|(?:\*\.)?[a-zA-Z0-9_-]+(?:\.[a-zA-Z0-9_-]+)*)/[^\s#]*""")

        /** The text of a script file. Throws when it is too large or no UTF-8. */
        fun textOf(bytes: ByteArray): String {
            if (bytes.size > MAX_BYTES) throw InvalidUserScript(R.string.userscript_error_file)
            return try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (_: CharacterCodingException) {
                throw InvalidUserScript(R.string.userscript_error_file)
            }
        }
    }
}

/** A script that is on, as a page gets it. */
internal data class RunningUserScript(
    val id: String,
    val source: String,
    val matches: List<String>,
    val exclusions: List<String>,
    val runAt: UserScript.RunAt,
    // Independent of the app's built-in scripts, even for identical source.
    val key: String = "user-" + UUID.randomUUID(),
)

/** The scripts in one file. One that cannot be read is left as it is. */
internal class UserScriptFile(private val file: File) {
    /** Null when the file is there but cannot be read. */
    fun read(): List<UserScript>? {
        if (!file.exists()) return emptyList()
        return runCatching {
            val list = JSONArray(file.readText())
            List(list.length()) { index ->
                val item = list.getJSONObject(index)
                UserScript(
                    id = item.getString("id"),
                    source = item.getString("source"),
                    name = item.getString("name"),
                    site = item.getString("site"),
                    enabled = item.getBoolean("enabled"),
                ).also { it.scope() }
            }
        }.getOrNull()
    }

    fun write(scripts: List<UserScript>) {
        val list = JSONArray()
        for (script in scripts) {
            list.put(
                JSONObject()
                    .put("id", script.id)
                    .put("source", script.source)
                    .put("name", script.name)
                    .put("site", script.site)
                    .put("enabled", script.enabled),
            )
        }
        val next = File(file.path + ".tmp")
        val written = runCatching {
            next.outputStream().use {
                it.write(list.toString().toByteArray())
                it.fd.sync()
            }
        }.isSuccess && next.moveOver(file)
        if (!written) {
            next.delete()
            throw InvalidUserScript(R.string.userscript_error_save)
        }
    }
}

/**
 * The reader's own scripts for websites. The app's part of the engine runs them
 * (`TaraUserScripts.sys.mjs`), without an extension. They are the phone's, not
 * the account's: signing out keeps them. Main thread only.
 */
object UserScripts {
    private const val FILE = "userscripts.json"

    private val _scripts = MutableStateFlow<List<UserScript>>(emptyList())
    val scripts: StateFlow<List<UserScript>> = _scripts.asStateFlow()

    private val _unreadable = MutableStateFlow(false)
    val unreadable: StateFlow<Boolean> = _unreadable.asStateFlow()

    private var file: UserScriptFile? = null
    private var running: List<RunningUserScript> = emptyList()
    private val pages: MutableSet<PageView> = Collections.newSetFromMap(WeakHashMap())
    private val writing = Mutex()

    private val scope = MainScope()
    private var loading: Job? = null

    /** Start disk I/O alongside Gecko startup. Only normal browser pages wait for it. */
    fun load(context: Context) {
        if (file != null) return
        val app = context.applicationContext
        val stored = UserScriptFile(File(app.noBackupFilesDir, FILE))
        file = stored
        loading = scope.launch {
            val saved = withContext(Dispatchers.IO) { stored.read() }
            val valid = saved != null && try {
                saved.all { script -> validSyntax(app, script.source) }
            } catch (_: Exception) {
                false
            }
            _unreadable.value = !valid
            if (valid) show(saved.orEmpty())
        }
    }

    internal fun whenLoaded(page: PageView, ready: () -> Unit) {
        val job = loading
        if (job == null || job.isCompleted || page !in pages) ready()
        else scope.launch {
            job.join()
            ready()
        }
    }

    private suspend fun validSyntax(context: Context, source: String): Boolean =
        withTimeoutOrNull(15_000) { Engine.isJavaScript(context, source) }
            ?: throw InvalidUserScript(R.string.userscript_error_save)

    /** From here on [page] gets the scripts that are on, except when it is private. */
    internal fun follow(page: PageView) {
        if (page.dataContext != null) return
        load(page.context)
        page.setUserScripts(running)
        pages += page
    }

    /** Throws [InvalidUserScript] when [script] cannot run. */
    suspend fun check(context: Context, script: UserScript) {
        withContext(Dispatchers.Default) { script.scope() }
        val isJavaScript = try {
            validSyntax(context, script.source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            throw InvalidUserScript(R.string.userscript_error_save)
        }
        if (!isJavaScript) throw InvalidUserScript(R.string.userscript_error_syntax)
    }

    suspend fun save(context: Context, script: UserScript) {
        check(context, script)
        change(context) { scripts ->
            if (scripts.any { it.id == script.id }) scripts.map { if (it.id == script.id) script else it } else scripts + script
        }
    }

    suspend fun turn(context: Context, id: String, on: Boolean) =
        change(context) { scripts -> scripts.map { if (it.id == id) it.copy(enabled = on) else it } }

    suspend fun remove(context: Context, id: String) = change(context) { scripts -> scripts.filter { it.id != id } }

    /** The text of a file the reader chose. */
    suspend fun read(context: Context, chosen: Uri): String = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(chosen)?.use { stream ->
                val limit = UserScript.MAX_BYTES + 1
                val buffer = ByteArray(limit)
                var size = 0
                while (size < limit) {
                    val count = stream.read(buffer, size, limit - size)
                    if (count < 0) break
                    size += count
                }
                buffer.copyOf(size)
            }
        }.getOrNull() ?: throw InvalidUserScript(R.string.userscript_error_file)
        UserScript.textOf(bytes)
    }

    private suspend fun change(context: Context, edit: (List<UserScript>) -> List<UserScript>) = writing.withLock {
        load(context)
        loading?.join()
        if (_unreadable.value) throw InvalidUserScript(R.string.userscript_error_unreadable)
        val next = edit(_scripts.value)
        // Leaving the screen must not come between the file and what runs.
        withContext(NonCancellable) {
            withContext(Dispatchers.IO) {
                next.forEach { it.scope() }
                checkNotNull(file).write(next)
            }
            show(next)
        }
    }

    private fun show(next: List<UserScript>) {
        _scripts.value = next
        val previous = running.associateBy { it.id }.toMutableMap()
        running = next.filter(UserScript::enabled).map { script ->
            val scope = script.scope()
            val old = previous[script.id]
            if (old != null && old.source == script.source) {
                previous.remove(script.id)
                old.copy(matches = scope.matches, exclusions = scope.exclusions, runAt = scope.runAt)
            } else {
                RunningUserScript(script.id, script.source, scope.matches, scope.exclusions, scope.runAt)
            }
        }
        pages.filterNot(PageView::isDestroyed).forEach { it.setUserScripts(running) }
        previous.values.forEach { Engine.forgetUserScript(it.key) }
    }
}
