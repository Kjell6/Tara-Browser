package de.kjell.zencompanion.ui.browser.translation

import android.content.Context
import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.engine.Engine
import de.kjell.zencompanion.engine.PageView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.mozilla.gecko.util.GeckoBundle

/** How long the engine may take to answer: to name a language it may have to fetch its list of models first. */
private const val LANGUAGE_MS = 30_000L

/** How long the first translated text may take, the engine's start included. */
private const val TRANSLATE_MS = 60_000L

/**
 * The engine's own page translation, the one Firefox has: models run on the phone
 * and come from Mozilla when the reader agrees to the download. A model reads
 * one language and writes another, one of the two always English; any other
 * pair goes through English and needs two. Nothing here sends page text
 * anywhere. The engine's side is in `TaraEngine.sys.mjs`.
 */
class GeckoPageTranslation(context: Context) {
    private val app = context.applicationContext

    private val packs: LanguagePacks = object : LanguagePacks {
        override suspend fun missingBytes(source: String, target: String): Long =
            Engine.ask(app, "Tara:TranslationMissing", pair(source, target))?.toLongOrNull()
                ?: error("The engine named no size.")

        override suspend fun download(source: String, target: String) {
            Engine.ask(app, "Tara:TranslationDownload", pair(source, target))
        }
    }

    private fun supports(language: String): Boolean = translationLanguageCode(language) in LANGUAGES

    /** One page's translation. */
    private inner class Page(private val view: () -> PageView?) : TranslatingPage {
        private suspend fun ask(
            event: String,
            message: GeckoBundle = GeckoBundle(),
            withinMs: Long = LANGUAGE_MS,
        ): String = withTimeoutOrNull(withinMs) { view()?.ask(event, message) }
            ?: error("The page did not answer.")

        override suspend fun language(): String? =
            ask("Tara:PageLanguage").ifEmpty { null }

        override suspend fun translate(source: String, target: String) {
            ask("Tara:TranslatePage", pair(source, target), TRANSLATE_MS)
        }

        override suspend fun isTranslated(): Boolean = ask("Tara:PageTranslated").toBoolean()

        override suspend fun translateAll() {
            ask("Tara:TranslateAll")
        }

        override suspend fun showOriginal(): Boolean = ask("Tara:ShowOriginal").toBoolean()
    }

    /** One for every page, so a pair of packs is asked about once per run. */
    private val automaticDownloads = TranslationDownloadPrompts()

    fun translator(
        scope: CoroutineScope,
        view: () -> PageView?,
        isActive: () -> Boolean,
        isVisible: () -> Boolean,
        currentSiteRule: () -> SiteTranslationRule,
        siteHost: () -> String?,
        isFinding: () -> Boolean,
    ): PageTranslator = PageTranslator(
        scope = scope,
        page = Page(view),
        packs = packs,
        supportsLanguage = ::supports,
        isActive = isActive,
        isVisible = isVisible,
        currentSiteRule = currentSiteRule,
        siteHost = siteHost,
        isFinding = isFinding,
        automaticDownloads = automaticDownloads,
    )

    private fun pair(source: String, target: String) = GeckoBundle().apply {
        putString("source", modelName(source))
        putString("target", modelName(target))
    }

    private fun modelName(language: String): String = when (val code = translationLanguageCode(language)) {
        "zh" -> "zh-Hans"
        TraditionalChinese -> "zh-Hant"
        else -> code
    }

    companion object {
        /**
         * What Mozilla has finished models for in both directions, as
         * [translationLanguageCode] names it: the released ones in
         * https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models-v2/records
         */
        val LANGUAGES: Set<String> = (
            "af ar az be bg bn bs ca cs da de el en es et eu fa fi fr gl gu he hi hr hu id is it ja kn ko lt lv " +
                "ml mr ms nb nl pl pt ro ru sk sl sq sr sv ta te th tl tr ug uk ur vi zh $TraditionalChinese"
            ).split(' ').toSet()
    }
}
