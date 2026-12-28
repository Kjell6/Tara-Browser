// Adapted from Leo9481's Tara Browser fork (MIT).
package de.kjell.zencompanion.ui.browser.translation

import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.data.shouldAutoTranslate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.util.Locale

/** The page as the engine translates it: all of it, by the engine itself. */
interface TranslatingPage {
    /** The language the page is written in, or null when it is anyone's guess. */
    suspend fun language(): String?

    /**
     * Has the engine translate the page, and everything it still adds. Answers
     * once translated text shows, and throws when the page stays as it is.
     */
    suspend fun translate(source: String, target: String)

    /** Whether the engine translated the document in the page. */
    suspend fun isTranslated(): Boolean

    /** Translates the rest of the page too, not only what is on screen and near it. */
    suspend fun translateAll()

    /**
     * Ends the translation. The engine does not keep the original: it loads the
     * page again, and this answers whether it does.
     */
    suspend fun showOriginal(): Boolean
}

/** The on-device translation models, downloaded on request only. */
interface LanguagePacks {
    /** How much is still to download before [source] can be translated into [target]; 0 when it is all here. */
    suspend fun missingBytes(source: String, target: String): Long
    suspend fun download(source: String, target: String)
}

/**
 * Language pairs automatic translation already asked to download this run.
 * The reader who said no is not asked again until the app restarts; a tap on
 * "Translate page" always asks.
 */
class TranslationDownloadPrompts {
    private val asked = mutableSetOf<Pair<String, String>>()

    /** True the first time this run asks about this pair, false after that. */
    fun shouldAsk(source: String, target: String): Boolean =
        synchronized(asked) { asked.add(source to target) }
}

/**
 * What the open page does when the reader picks a site's new rule.
 * iOS port: `SiteRulePageAction` and `PageTranslator.pageAction(for:state:)`
 * in `Browser/Translation/PageTranslator.swift`.
 */
enum class SiteRuleAction {
    NONE,
    TRANSLATE,
    SHOW_ORIGINAL,
}

/**
 * Only "Always translate" and "Never translate" act on the page on screen, and
 * only from the states where that means something: a page that is not
 * translated yet starts, a translated one goes back to its original. The
 * "Default" rule changes nothing on the open page.
 */
fun siteRuleAction(rule: SiteTranslationRule, state: PageTranslationState): SiteRuleAction =
    when (rule) {
        SiteTranslationRule.ALWAYS -> when (state) {
            PageTranslationState.Idle, is PageTranslationState.Failed -> SiteRuleAction.TRANSLATE
            else -> SiteRuleAction.NONE
        }
        SiteTranslationRule.NEVER -> when (state) {
            // Preparing and downloading included: a job that has not written
            // anything yet must not go on to translate a page the reader said
            // no to. Showing the original advances the token those runs check.
            PageTranslationState.Preparing,
            is PageTranslationState.NeedsDownload,
            PageTranslationState.Downloading,
            PageTranslationState.Translating,
            PageTranslationState.Translated -> SiteRuleAction.SHOW_ORIGINAL
            else -> SiteRuleAction.NONE
        }
        SiteTranslationRule.DEFAULT -> SiteRuleAction.NONE
    }

/**
 * What translates a page without the reader's tap: the reader's rules, or the
 * site this tab translated already.
 * iOS port: `PageTranslationTrigger` in `Browser/Translation/PageTranslator.swift`.
 */
enum class PageTranslationTrigger {
    /** The site's "Always translate" rule or the switch in Settings. */
    RULES,

    /**
     * The reader translated a page of this site in this tab, so the site's next
     * document is translated too, the way Safari keeps translating within a
     * site. Only that page's language is translated again.
     */
    REMEMBERED_SITE,
}

/**
 * How long the language packs may take before the run gives up. This is only
 * the safety net for a network that drops mid-download: an offline phone is
 * answered at once by the packs themselves, and two models may honestly
 * take minutes on a slow connection, so the cap is generous.
 */
const val PageTranslationDownloadTimeoutMs = 300_000L

/**
 * One page's translation, from the tap on "Translate page" to "Show original".
 *
 * The engine does the page itself; this class decides whether and when. A run
 * token numbers every translation of the tab: an answer that belongs to an
 * older one is dropped.
 *
 * [autoTranslate] runs the same flow without the reader asking: a page that is
 * already in the right language, or cannot be translated, is left alone
 * without a notice, and a language pack is offered at most once per run.
 */
class PageTranslator(
    private val scope: CoroutineScope,
    private val page: TranslatingPage,
    private val packs: LanguagePacks,
    private val supportsLanguage: (String) -> Boolean = { true },
    private val targetLanguage: () -> String = ::pageTranslationTarget,
    /**
     * Whether this page's tab is the active one. Only that page may show the
     * download question, so it is asked at the moment the run would claim the
     * pair, not from what was true when the run started.
     */
    private val isActive: () -> Boolean = { true },
    /**
     * Whether this page's view is on screen, as opposed to only its tab being
     * the active one: the tab overview keeps the active page composed behind
     * it, and a question asked there would be hidden. Read at the claim point,
     * like [isActive].
     */
    private val isVisible: () -> Boolean = { true },
    /**
     * The site's rule for the page as it stands now. An automatic run that
     * reaches the download question reads it: another tab may have marked the
     * site "Never translate" while this page was still being read.
     */
    private val currentSiteRule: () -> SiteTranslationRule = { SiteTranslationRule.DEFAULT },
    /** The page's host. The tab remembers the site it translated by it, in memory only. */
    private val siteHost: () -> String? = { null },
    /**
     * Whether the reader has find open on this page. Its matches can be
     * anywhere, so a run started while it is open translates the whole page.
     */
    private val isFinding: () -> Boolean = { false },
    /** Shared by a page's translators, so a pair is asked about once per run. */
    private val automaticDownloads: TranslationDownloadPrompts = TranslationDownloadPrompts(),
    /**
     * How long both packs may take before the download is taken for failed.
     * A test shrinks it; the reader waits at most this long offline.
     */
    private val downloadTimeoutMs: Long = PageTranslationDownloadTimeoutMs,
) {
    private val _state = MutableStateFlow<PageTranslationState>(PageTranslationState.Idle)
    val state: StateFlow<PageTranslationState> = _state.asStateFlow()

    /** Numbers the run the state belongs to. */
    private var run = 0

    /** The page being translated. */
    private var job: TranslationRun? = null

    /** The reader asked for the original: automatic translation stays off this document. */
    private var optedOut = false

    /** The next document is the same page loaded again, because the reader wanted its original. */
    private var originalOnItsWay = false

    /** [optedOut] only comes from [originalOnItsWay], not from this document's reader. */
    private var optedOutByReload = false

    /** Counts the documents the page has shown. */
    private var documents = 0

    /**
     * Automatic translation reached work the reader cannot see while the page
     * was not on screen. Nothing is translated in a background tab, and the
     * download question can only be shown on screen, so the run waits for
     * [pageBecameActive] instead of going on.
     */
    private var waitingForScreen = false

    /**
     * The page came on screen at some point since this run started, even if
     * that was while it was still being read. [pageBecameActive] is then too
     * early to know whether the run will ever want the question, so the claim
     * point reads this instead of waiting for another switch.
     */
    private var activeSinceStart = false

    /**
     * What asked for the page the last time it came on screen, or null when
     * nothing did. A run whose preparation was still under way at that moment
     * reads it before it goes on: the reader may have set a site back to
     * Default while the page was in the background, and then there is nothing
     * left to translate.
     */
    private var screenTrigger: PageTranslationTrigger? = null

    /**
     * The site this tab translated, and the language its page was in. A new
     * document of the same site is translated again without a tap, the way
     * Safari keeps translating within a site. Nothing is written down, so a
     * private tab keeps it as any other does, and it goes with the tab.
     */
    var rememberedSite: String? = null
        private set
    private var rememberedSource: String? = null

    /**
     * The site of the document the page shows, as [reset] last reported it. A
     * load that fails leaves the document before it on screen, while the site
     * settings may already name the failed address: only a rule for this site
     * may act on the page.
     */
    var documentSite: String? = null
        private set

    /** One page's run: who asked for it, and what it translates into. */
    private class TranslationRun(
        val quiet: Boolean,
        val trigger: PageTranslationTrigger,
        val target: String,
        /** Whether a finished run makes the tab remember the site. */
        val remembers: Boolean,
    ) {
        var source: String = ""
    }

    /** The reader asked for the page in their language. */
    fun translate() {
        if (_state.value.isBusy) return
        start(auto = false)
    }

    /**
     * The reader set the site to "Always translate" from its settings: the
     * open page is translated at once, like a tap, but the tab does not
     * remember the site for that. The rule itself carries the site from now
     * on, and once the reader sets it back the next page stays as it is.
     */
    fun translateFromRule() {
        if (_state.value.isBusy) return
        start(auto = false, remembers = false)
    }

    /**
     * The page was going to be translated without the reader asking: the same
     * run as [translate], but a page that needs nothing (already in the target
     * language, unknown, unsupported, failed) ends back at [PageTranslationState.Idle]
     * with no notice, and a language pack is offered at most once per pair.
     * Does nothing once the reader showed the original of this document, or
     * while something other than an idle page is under way.
     *
     * [allowDownloadPrompt] is false for a page the reader is not looking at:
     * nothing is translated there until the tab comes on screen, and the
     * download question can only be shown there either. Such a page waits for
     * [pageBecameActive] instead of going on. [trigger] says what asked for the
     * run: a site this tab translated is only translated in the language the
     * reader translated it in.
     */
    fun autoTranslate(
        allowDownloadPrompt: Boolean = true,
        trigger: PageTranslationTrigger = PageTranslationTrigger.RULES,
    ) {
        if (_state.value != PageTranslationState.Idle) return
        if (optedOut) return
        start(auto = true, allowDownloadPrompt, trigger)
    }

    /**
     * What translates the page at [url] without the reader asking, if anything
     * does: the reader's rules, or the site this tab translated already. A site
     * marked "Never translate" is never translated by itself, and a page that
     * is not a web page is never one of these.
     */
    fun autoTrigger(rule: SiteTranslationRule, autoEnabled: Boolean, url: String): PageTranslationTrigger? {
        if (shouldAutoTranslate(rule, autoEnabled, url)) return PageTranslationTrigger.RULES
        if (rule == SiteTranslationRule.NEVER) return null
        val host = runCatching { URI(url.trim()).host?.lowercase(Locale.ROOT) }.getOrNull() ?: return null
        return if (host == rememberedSite) PageTranslationTrigger.REMEMBERED_SITE else null
    }

    /**
     * The page came on screen. Automatic translation that waited for its tab
     * starts now, if [trigger] still asks for it: the caller reads the rules
     * and the tab's memory again, since either may have changed while the page
     * was in the background, and null blocks the run. A run still being
     * prepared remembers the screen and hands its work on as soon as
     * preparation reaches the point that needs it, and it reads [trigger]
     * there before it translates or asks for a download.
     */
    fun pageBecameActive(trigger: PageTranslationTrigger?) {
        activeSinceStart = true
        screenTrigger = trigger
        if (!waitingForScreen) return
        waitingForScreen = false
        if (trigger == null) return
        autoTranslate(trigger = trigger)
    }

    private fun start(
        auto: Boolean,
        allowDownloadPrompt: Boolean = true,
        trigger: PageTranslationTrigger = PageTranslationTrigger.RULES,
        remembers: Boolean = !auto || trigger == PageTranslationTrigger.REMEMBERED_SITE,
    ) {
        waitingForScreen = false
        activeSinceStart = false
        screenTrigger = null
        val target = translationLanguageCode(targetLanguage())
        if (target.isEmpty()) {
            _state.value = if (auto) {
                PageTranslationState.Idle
            } else {
                PageTranslationState.Failed(PageTranslationFailure.UNKNOWN_LANGUAGE)
            }
            return
        }
        val current = ++run
        _state.value = PageTranslationState.Preparing
        val job = TranslationRun(
            quiet = auto,
            trigger = trigger,
            target = target,
            remembers = remembers,
        )
        this.job = job
        scope.launch { prepare(current, job, allowDownloadPrompt) }
    }

    /** Reads the page's language and either starts the run or asks about the language pack. */
    private suspend fun prepare(current: Int, job: TranslationRun, allowDownloadPrompt: Boolean) {
        val named = attempt { page.language().orEmpty() }
        if (current != run) return
        if (named == null) {
            fail(current, PageTranslationFailure.ENGINE, job.quiet)
            return
        }
        val source = translationLanguageCode(named)
        if (source.isEmpty() || source == "und") {
            fail(current, PageTranslationFailure.UNKNOWN_LANGUAGE, job.quiet)
            return
        }
        // One language on both sides is not a translation: leave the page alone.
        if (source == job.target) {
            fail(current, PageTranslationFailure.SAME_LANGUAGE, job.quiet)
            return
        }
        // Within a site: only a page in the language the reader translated is
        // translated again. A page of the same site in another language is left
        // alone, as Safari leaves it.
        if (triggerNow(job) == PageTranslationTrigger.REMEMBERED_SITE && source != rememberedSource) {
            fail(current, PageTranslationFailure.SAME_LANGUAGE, quiet = true)
            return
        }
        if (!supportsLanguage(source) || !supportsLanguage(job.target)) {
            fail(current, PageTranslationFailure.UNSUPPORTED_PAIR, job.quiet)
            return
        }
        val missing = attempt { packs.missingBytes(source, job.target) }
        if (current != run) return
        // The site may have been marked "Never translate" from another tab
        // while this page was still being read. An automatic run does not
        // translate a page the reader said no to; a tap of their own does.
        if (job.quiet && currentSiteRule() == SiteTranslationRule.NEVER) {
            _state.value = PageTranslationState.Idle
            return
        }
        // The page came on screen while this run was still being read, and
        // nothing asked for it then: the reader set the site back to Default
        // (or stopped the page being translated by itself) while the tab was
        // in the background. The run was only waiting for its screen, so it
        // ends quietly instead of translating or asking for a download.
        if (job.quiet && activeSinceStart && screenTrigger == null) {
            _state.value = PageTranslationState.Idle
            return
        }
        // What asks for the page now may have changed from a rule to the
        // site this tab remembers while the packs were checked: that only
        // carries a page in the language the reader translated.
        if (triggerNow(job) == PageTranslationTrigger.REMEMBERED_SITE && source != rememberedSource) {
            _state.value = PageTranslationState.Idle
            return
        }
        // The page the reader is not looking at is not translated on its own,
        // models on the device or not: automatic work waits until its tab is
        // the active one and its view is on screen, the same as the download
        // question it may have to ask. The reader's own tap is never held back.
        if (job.quiet && !canAskForDownload(allowDownloadPrompt)) {
            _state.value = PageTranslationState.Idle
            waitingForScreen = true
            return
        }
        job.source = source
        if (missing != 0L) {
            // Automatic translation asks once per pair per run; after that
            // the page waits for the reader's own tap.
            if (job.quiet && !automaticDownloads.shouldAsk(source, job.target)) {
                fail(current, PageTranslationFailure.ENGINE, quiet = true)
                return
            }
            _state.value = PageTranslationState.NeedsDownload(source, job.target, missing)
            return
        }
        begin(current, job)
    }

    /**
     * Whether this run may work on the page as it is now: the page's tab has to
     * be the active one at this moment, not when the run started, nothing may
     * cover its view (the tab overview and the reader keep the page composed
     * behind them), and it must either be allowed from the start or have come
     * on screen while preparation was still going.
     */
    private fun canAskForDownload(allowDownloadPrompt: Boolean): Boolean =
        isActive() && isVisible() && (allowDownloadPrompt || activeSinceStart)

    /** The reader said yes to the download: models first, then the page. */
    fun confirmDownload() {
        val needs = _state.value as? PageTranslationState.NeedsDownload ?: return
        val job = job ?: return
        // The site may have been marked "Never translate" in another page while
        // this question waited: the automatic run gives way instead of
        // downloading. The reader's own tap is theirs to finish.
        if (job.quiet && currentSiteRule() == SiteTranslationRule.NEVER) {
            withdrawDownload()
            return
        }
        val current = ++run
        _state.value = PageTranslationState.Downloading
        scope.launch {
            // A network that drops can leave a download pending for ever. The
            // run then ends as failed and the page stays as it was, as on iOS.
            val ok = attempt {
                withTimeoutOrNull(downloadTimeoutMs) {
                    packs.download(needs.sourceLang, needs.targetLang)
                    true
                }
            } ?: false
            if (current != run) return@launch
            if (!ok) {
                fail(current, PageTranslationFailure.ENGINE, job.quiet)
                return@launch
            }
            begin(current, job)
        }
    }

    /** The dialog was dismissed: nothing downloaded, the page as it was. */
    fun cancelDownload() {
        if (_state.value !is PageTranslationState.NeedsDownload) return
        withdrawDownload()
    }

    /**
     * The download question is about to be shown: an automatic run reads the
     * site's rule again first. The reader may have marked the site "Never
     * translate" in another page while this question waited, and then there is
     * nothing left to ask. Withdrawing takes the question away and downloads
     * nothing. The reader's own tap is theirs to finish, and a download they
     * already confirmed is not stopped either.
     */
    fun revalidateDownloadPrompt() {
        if (_state.value !is PageTranslationState.NeedsDownload) return
        val job = job ?: return
        if (!job.quiet || currentSiteRule() != SiteTranslationRule.NEVER) return
        withdrawDownload()
    }

    /** A question no longer wanted: back to the plain page. */
    private fun withdrawDownload() {
        waitingForScreen = false
        ++run
        _state.value = PageTranslationState.Idle
    }

    /**
     * Back to the page as it was written, even in the middle of a run. The page
     * loads again for that, unless nothing of it was translated yet.
     */
    fun showOriginal() {
        // Automatic translation does not put it back under the reader, and the
        // tab stops translating the site by itself, as Safari does.
        optedOut = true
        optedOutByReload = false
        forgetRememberedSite()
        waitingForScreen = false
        val before = _state.value
        val current = ++run
        _state.value = PageTranslationState.Idle
        if (before == PageTranslationState.Preparing || before is PageTranslationState.NeedsDownload) return
        endTranslation {
            // The page still reads translated: the way back stays on offer.
            if (current == run && before == PageTranslationState.Translated) _state.value = before
        }
    }

    /** Has the engine drop its translation, which loads the page again if there is one. */
    private fun endTranslation(onFailure: () -> Unit = {}) {
        val documentsBefore = documents
        // Said first: the new document can be here before the answer is.
        originalOnItsWay = true
        scope.launch {
            val reloads = attempt { page.showOriginal() }
            if (reloads != true) {
                // It did not load again. A document that came meanwhile is another one.
                if (documents == documentsBefore) originalOnItsWay = false
                if (documents == documentsBefore + 1 && optedOutByReload) optedOut = false
            }
            if (reloads == null) onFailure()
        }
    }

    /**
     * The address changed inside the same document, as a single-page app does.
     * An idle page that is meant to translate gets another run: the new view
     * may be in another language. A translated page needs nothing, since the
     * engine translates new text as it appears. [trigger] is what asked for the page,
     * or null when nothing did.
     */
    fun routeChanged(
        trigger: PageTranslationTrigger?,
        allowDownloadPrompt: Boolean = true,
    ) {
        if (trigger == null) return
        if (optedOut) return
        if (_state.value != PageTranslationState.Idle) return
        autoTranslate(allowDownloadPrompt, trigger)
    }

    /** Has the engine translate the page. The spinner stays until translated text shows. */
    private suspend fun begin(current: Int, job: TranslationRun) {
        _state.value = PageTranslationState.Translating
        val done = attempt { page.translate(job.source, job.target) }
        if (current != run) return
        if (done == null) {
            // The engine may only be late: without this it would still translate
            // a page the reader was told is not.
            endTranslation()
            fail(current, PageTranslationFailure.ENGINE, job.quiet)
            return
        }
        _state.value = PageTranslationState.Translated
        rememberPage(job)
        // The find bar may be up already, and only now can the engine be told.
        if (isFinding()) findInPageOpened()
    }

    /**
     * What asks for [job]'s page now: an automatic run that came on screen
     * while it was being read answers to what the tab asked for then, which
     * may no longer be the rule that started it.
     */
    private fun triggerNow(job: TranslationRun): PageTranslationTrigger =
        if (job.quiet && activeSinceStart) screenTrigger ?: job.trigger else job.trigger

    /**
     * The tab remembers the site it translated, so its next document is
     * translated without a tap, as Safari does.
     */
    private fun rememberPage(job: TranslationRun) {
        // Only a translation the reader asked for, or one continuing a site
        // this tab already translated, makes the tab remember the site. A run
        // the settings switch or the site's own "Always translate" rule started
        // leaves the next document alone, so turning automatic translation off
        // stops it too.
        if (!job.remembers) return
        // An automatic run the site's rule took over while it was being read
        // translates under that rule, not under the tab's memory: its page
        // must not replace the language the reader translated the site in.
        if (job.quiet && triggerNow(job) != PageTranslationTrigger.REMEMBERED_SITE) return
        val pageHost = siteHost()?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return
        rememberedSite = pageHost
        rememberedSource = job.source
    }

    /**
     * The reader opened find on this page. Its matches can be anywhere, so the
     * engine goes on to translate all of it instead of the part on screen.
     */
    fun findInPageOpened() {
        if (_state.value != PageTranslationState.Translating && _state.value != PageTranslationState.Translated) return
        scope.launch { attempt { page.translateAll() } }
    }

    /**
     * A new document went into the page: what was translated is gone with it.
     * The exception is a page Back brings up as it was left, translated.
     *
     * [host] is the site the new document is on. A document of another site
     * ends the tab's memory of translating the last one, the way Safari stops
     * translating when the reader leaves the site. Null means the site is not
     * known (a page whose view went away): what the tab remembers stays.
     */
    fun reset(host: String? = null) {
        val current = ++run
        documents++
        waitingForScreen = false
        activeSinceStart = false
        screenTrigger = null
        optedOut = originalOnItsWay
        optedOutByReload = originalOnItsWay
        originalOnItsWay = false
        val pageHost = host?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        if (pageHost != null) {
            documentSite = pageHost
            if (pageHost != rememberedSite) forgetRememberedSite()
        }
        _state.value = PageTranslationState.Idle
        if (pageHost == null || optedOut) return
        scope.launch {
            val translated = attempt { page.isTranslated() } == true
            if (translated && current == run && _state.value == PageTranslationState.Idle) {
                _state.value = PageTranslationState.Translated
            }
        }
    }

    /** The reader showed the original, or left the site: no site is translated by itself. */
    private fun forgetRememberedSite() {
        rememberedSite = null
        rememberedSource = null
    }

    /**
     * The reader picked a rule for the site of the page on screen. A site
     * marked "Never translate" is not this tab's to translate by itself any
     * more: its memory goes, so a reload or the site's next page stays as it
     * is, the same as when the reader shows the original.
     */
    fun siteRuleChanged(rule: SiteTranslationRule) {
        if (rule != SiteTranslationRule.NEVER) return
        val pageHost = siteHost()?.trim()?.lowercase(Locale.ROOT) ?: return
        if (pageHost == rememberedSite) forgetRememberedSite()
    }

    /** The failure was shown; the menu goes back to its plain label. */
    fun clearFailure() {
        if (_state.value is PageTranslationState.Failed) _state.value = PageTranslationState.Idle
    }

    /**
     * [quiet] is automatic translation: the reader did not ask, so a page that
     * cannot be translated simply stays as it is with no notice.
     */
    private fun fail(current: Int, reason: PageTranslationFailure, quiet: Boolean = false) {
        if (current != run) return
        ++run
        _state.value = if (quiet) PageTranslationState.Idle else PageTranslationState.Failed(reason)
    }

    /** What [block] answers, or null when it failed. */
    private suspend fun <T : Any> attempt(block: suspend () -> T?): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
