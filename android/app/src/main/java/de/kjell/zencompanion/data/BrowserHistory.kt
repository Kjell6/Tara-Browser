package de.kjell.zencompanion.data

import android.content.Context
import android.net.Uri
import de.kjell.zencompanion.util.moveOver
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * One address the reader has been to. A second visit updates the entry, so the
 * list holds each page once, at the time it was last open.
 */
data class BrowserVisit(
    val url: String,
    val title: String,
    val lastVisited: Long,
    val visits: Int,
    /** 0 for a page from before this was written down. */
    val firstVisited: Long = 0,
    /** What the visits were worth at the last one, see [SuggestionRanking]. Null for a page from before this was written down. */
    val points: Double? = null,
    /** The reader swiped the page out of the suggestions. It stays in the history. */
    val neverSuggest: Boolean = false,
) {
    val host: String
        get() = hostOf(url)

    /** The address without its scheme, so two pages of a site can be told apart. */
    val displayAddress: String
        get() = url.substringAfter("://", url).removePrefix("www.").removeSuffix("/")
}

internal fun hostOf(url: String): String {
    val host = url.substringAfter("://", url).substringBefore('/').substringBefore('?').substringBefore('#')
    return host.removePrefix("www.")
}

internal const val MAX_HISTORY_ENTRIES = 5_000

/** The address history keeps, or null for what is not a web page. A jump inside a page is the same page. */
internal fun historyAddress(url: String?): String? {
    if (url.isNullOrEmpty()) return null
    val scheme = url.substringBefore(':', "").lowercase()
    if (scheme != "http" && scheme != "https") return null
    return withoutCredentials(url.substringBefore('#'))
}

/** Without `user:pass@`: a login typed into an address does not belong in a history file. */
private fun withoutCredentials(address: String): String {
    val authorityStart = address.indexOf("://") + 3
    if (authorityStart < 3) return address
    val authorityEnd = address.indexOfAny(charArrayOf('/', '?'), authorityStart).takeIf { it >= 0 } ?: address.length
    val at = address.lastIndexOf('@', authorityEnd - 1)
    if (at < authorityStart) return address
    return address.substring(0, authorityStart) + address.substring(at + 1)
}

/** [visits] newest first, with the page at the top and the oldest over the limit gone. */
internal fun withVisit(
    visits: List<BrowserVisit>,
    url: String?,
    title: String,
    now: Long,
    limit: Int = MAX_HISTORY_ENTRIES,
): List<BrowserVisit> {
    val address = historyAddress(url) ?: return visits
    val earlier = visits.firstOrNull { it.url == address }
    val visit = BrowserVisit(
        url = address,
        title = title.ifEmpty { earlier?.title.orEmpty() },
        lastVisited = now,
        visits = (earlier?.visits ?: 0) + 1,
        firstVisited = earlier?.firstVisited ?: now,
        points = (earlier?.let { SuggestionRanking.points(it, now) } ?: 0.0) + 1,
        neverSuggest = earlier?.neverSuggest ?: false,
    )
    return (listOf(visit) + visits.filter { it.url != address }).take(limit)
}

/**
 * Stored history as it should read, or null when it already does: every address
 * goes through [historyAddress], so a login an older build saved goes, a page
 * that is not one goes, and two entries that end up at the same page become one.
 * The caller writes a cleaned list back, so the old file loses the logins too.
 */
internal fun cleanedHistory(visits: List<BrowserVisit>): List<BrowserVisit>? {
    val cleaned = mutableListOf<BrowserVisit>()
    // Looked up, not searched: this runs over thousands of pages at launch.
    val places = HashMap<String, Int>()
    visits.forEach { visit ->
        val address = historyAddress(visit.url) ?: return@forEach
        val at = places[address]
        if (at == null) {
            places[address] = cleaned.size
            cleaned += visit.copy(url = address)
            return@forEach
        }
        val kept = cleaned[at]
        // The newer of the two names the page, unless it arrived without a title.
        val visitIsNewer = visit.lastVisited >= kept.lastVisited
        val newer = if (visitIsNewer) visit else kept
        val older = if (visitIsNewer) kept else visit
        cleaned[at] = kept.copy(
            title = newer.title.ifEmpty { older.title },
            lastVisited = newer.lastVisited,
            visits = kept.visits + visit.visits,
            firstVisited = minOf(kept.firstVisited, visit.firstVisited),
            points = SuggestionRanking.sum(kept, visit),
            neverSuggest = kept.neverSuggest || visit.neverSuggest,
        )
    }
    return if (cleaned == visits) null else cleaned
}

/**
 * What was recorded while the file was still being read, on top of the [saved]
 * pages. A page in both keeps the day it was first open. May be over the limit.
 */
internal fun withSaved(recorded: List<BrowserVisit>, saved: List<BrowserVisit>): List<BrowserVisit> =
    (recorded + saved).let { cleanedHistory(it) ?: it }

/** [visits] with the page at [address] under its real title, once the page has one. */
internal fun withVisitTitle(visits: List<BrowserVisit>, address: String, title: String): List<BrowserVisit> {
    if (title.isEmpty() || visits.none { it.url == address && it.title != title }) return visits
    return visits.map { if (it.url == address) it.copy(title = title) else it }
}

/** The sites no page of which was open before [since], by their host without a port. */
internal fun hostsFirstVisitedSince(visits: List<BrowserVisit>, since: Long): Set<String> =
    firstVisits(visits).filterValues { it >= since }.keys

/** When each site of [visits] was first open, by its host without a port. */
internal fun firstVisits(visits: List<BrowserVisit>): Map<String, Long> =
    visits.groupBy { it.host.lowercase().replace(PORT, "") }
        .mapValues { (_, pages) -> pages.minOf(BrowserVisit::firstVisited) }

private val PORT = Regex(":\\d+$")

/** What is searched for, by the history and the archive alike. */
internal fun searchWords(text: String) = text.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

private fun BrowserVisit.matches(words: List<String>): Boolean {
    val title = title.lowercase()
    val address = url.lowercase()
    return words.all { it in title || it in address }
}

/** Every word must appear in the title or the address. */
internal fun searchVisits(visits: List<BrowserVisit>, query: String): List<BrowserVisit> {
    val words = searchWords(query)
    return if (words.isEmpty()) visits else visits.filter { it.matches(words) }
}

private const val MINIMUM_TYPED_LETTERS = 2

private val NON_WORD_CHARACTERS = Regex("[^\\p{L}\\p{N}]+")

private fun tokens(text: String) = text.lowercase().split(NON_WORD_CHARACTERS).filter { it.isNotEmpty() }

/** The typed text as words, without the parts every address shares. */
private fun typedWords(text: String): List<String> {
    var value = text.trim().lowercase()
    listOf("https://", "http://", "www.").forEach { value = value.removePrefix(it) }
    return tokens(value)
}

/** A letter or number, exactly what [NON_WORD_CHARACTERS] leaves standing. */
private fun isWordCharacter(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
    Character.MODIFIER_LETTER, Character.OTHER_LETTER,
    Character.DECIMAL_DIGIT_NUMBER, Character.LETTER_NUMBER, Character.OTHER_NUMBER,
    -> true
    else -> false
}

/**
 * Whether a word of [text] starts with [word]; both lowercase, [word] one of
 * [tokens]. Only compare the full prefix at word boundaries:
 * cutting every title and address into words, thousands of pages per typed
 * letter, held up the keyboard.
 */
internal fun hasWordStartingWith(text: String, word: String): Boolean {
    if (word.isEmpty()) return false
    var at = text.indexOf(word.first())
    while (at >= 0) {
        if ((at == 0 || !isWordCharacter(text.codePointBefore(at))) && text.startsWith(word, at)) return true
        at = text.indexOf(word.first(), at + 1)
    }
    return false
}

private fun BrowserVisit.isCloseMatch(typed: List<String>): Boolean {
    val name = title.lowercase()
    val address = displayAddress.substringBefore('?').lowercase()
    return typed.all { word -> hasWordStartingWith(name, word) || hasWordStartingWith(address, word) }
}

/**
 * Up to [limit] pages for the text in the address field, leaving out the page
 * that is already open. Only a real match counts: every typed word must start
 * a word of the page's title or address. The best comes first, by what
 * [SuggestionRanking] says it is worth.
 */
internal fun visitSuggestions(
    visits: List<BrowserVisit>,
    text: String,
    current: String? = null,
    limit: Int = SuggestionRanking.MAX_PAGES,
    now: Long = System.currentTimeMillis(),
): List<RankedVisit> {
    val typed = typedWords(text)
    if (typed.sumOf { it.length } < MINIMUM_TYPED_LETTERS) return emptyList()
    val open = historyAddress(current)
    return visits
        .filter { !it.neverSuggest && it.url != open && it.isCloseMatch(typed) }
        // Worked out once per page: this runs on every keystroke.
        .map { RankedVisit(it, SuggestionRanking.value(it, it.host.lowercase().startsWith(typed.first()), now)) }
        .sortedByDescending { it.value }
        .take(limit)
}

/**
 * The pages opened in the browser, on this phone only: it never enters Zen's
 * data and stays out of device backups. It is the phone's, not the account's,
 * so signing out keeps it; entries go one at a time, from the history list.
 *
 * iOS port: `BrowserHistoryStore` in `Browser/BrowserHistory.swift`.
 */
object BrowserHistory {
    private const val FILE = "browser-history.json"
    private const val SAVE_DELAY_MS = 1_000L

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private var file: File? = null
    private var pendingSave: Job? = null
    private val loadLock = Any()
    private var cleared = false

    /** Pages open at this time or later went while the file was still being read. */
    private var removedFrom = Long.MAX_VALUE

    private val _visits = MutableStateFlow<List<BrowserVisit>>(emptyList())
    /** Newest first. */
    val visits: StateFlow<List<BrowserVisit>> = _visits.asStateFlow()

    /** Gets the sites of entries that go while what the sites stored stays, see [firstVisits]. */
    var onForget: ((Map<String, Long>) -> Unit)? = null

    private fun forget(visits: List<BrowserVisit>) {
        if (visits.isNotEmpty()) onForget?.invoke(firstVisits(visits))
    }

    fun start(context: Context) {
        val stored = File(context.filesDir, FILE)
        file = stored
        scope.launch {
            val saved = runCatching { decode(stored.readText()) }.getOrDefault(emptyList())
            // Locked, because a merge into an empty list can't tell that list
            // from one a sign-out has just emptied.
            synchronized(loadLock) {
                // A sign-out while this was reading must not bring the list back.
                if (cleared) return@launch
                val kept = saved.filter { it.lastVisited < removedFrom }
                val all = _visits.updateAndGet { withSaved(it, kept) }
                if (all.size > MAX_HISTORY_ENTRIES) {
                    forget(all.drop(MAX_HISTORY_ENTRIES))
                    _visits.update { it.take(MAX_HISTORY_ENTRIES) }
                }
                // Older builds saved the login a page was opened with: the file
                // is written again so it no longer holds them either.
                if (_visits.value != saved) write()
            }
        }
    }

    fun record(url: String?, title: String) {
        val address = historyAddress(url) ?: return
        val full = _visits.value.takeIf { it.size == MAX_HISTORY_ENTRIES }
        if (full != null && full.none { it.url == address }) forget(listOf(full.last()))
        _visits.update { withVisit(it, url, title, System.currentTimeMillis()) }
        scheduleSave()
    }

    fun updateTitle(address: String, title: String) {
        _visits.update { withVisitTitle(it, address, title) }
        scheduleSave()
    }

    fun remove(visit: BrowserVisit) {
        forget(_visits.value.filter { it.url == visit.url })
        _visits.update { visits -> visits.filter { it.url != visit.url } }
        scheduleSave()
    }

    /** Leaves the page out of the suggestions, or offers it again. */
    fun setSuggested(suggested: Boolean, visit: BrowserVisit) {
        _visits.update { visits -> visits.map { if (it.url == visit.url) it.copy(neverSuggest = !suggested) else it } }
        scheduleSave()
    }

    /** Takes out every page that was open at [since] or later. */
    fun removeSince(since: Long) {
        synchronized(loadLock) {
            removedFrom = minOf(removedFrom, since)
            _visits.update { visits -> visits.filter { it.lastVisited < since } }
        }
        // At once: the app may be gone right after.
        pendingSave?.cancel()
        pendingSave = scope.launch { write() }
    }

    fun clear() {
        synchronized(loadLock) {
            cleared = true
            _visits.value = emptyList()
        }
        pendingSave?.cancel()
        pendingSave = null
        scope.launch {
            file?.delete()
            temporaryFile()?.delete()
        }
    }

    /** The app is leaving and may not come back: a waiting save goes now. */
    fun saveNow() {
        if (pendingSave?.isActive != true) return
        pendingSave?.cancel()
        pendingSave = scope.launch { write() }
    }

    fun suggestions(text: String, current: String?): List<RankedVisit> =
        visitSuggestions(_visits.value, text, current)

    private fun scheduleSave() {
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(SAVE_DELAY_MS)
            write()
        }
    }

    private fun write() {
        val target = file ?: return
        val temp = temporaryFile() ?: return
        runCatching {
            temp.writeText(encode(_visits.value))
            temp.moveOver(target)
        }
    }

    private fun temporaryFile(): File? = file?.let { File(it.parentFile, "$FILE.tmp") }

    private fun encode(visits: List<BrowserVisit>): String = JSONArray().apply {
        visits.forEach { visit ->
            put(
                JSONObject()
                    .put("url", visit.url)
                    .put("title", visit.title)
                    .put("lastVisited", visit.lastVisited)
                    .put("visits", visit.visits)
                    .put("firstVisited", visit.firstVisited)
                    // Left out while null.
                    .putOpt("points", visit.points)
                    .putOpt("neverSuggest", true.takeIf { visit.neverSuggest }),
            )
        }
    }.toString()

    private fun decode(text: String): List<BrowserVisit> {
        val array = JSONArray(text)
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            BrowserVisit(
                url = item.getString("url"),
                title = item.optString("title"),
                lastVisited = item.getLong("lastVisited"),
                visits = item.optInt("visits", 1),
                firstVisited = item.optLong("firstVisited"),
                points = item.optDouble("points").takeUnless { it.isNaN() },
                neverSuggest = item.optBoolean("neverSuggest"),
            )
        }
    }
}
