package de.kjell.zencompanion.ui.browser.translation

import android.content.Context
import de.kjell.zencompanion.engine.Engine
import org.mozilla.gecko.util.GeckoBundle

/**
 * The engine's own translation, the one Firefox has: models run on the phone
 * and come from Mozilla when the reader agrees to the download. A model reads
 * one language and writes another, one of the two always English; any other
 * pair goes through English and needs two. Nothing here sends page text
 * anywhere. The engine's side is in `TaraEngine.sys.mjs`.
 */
class GeckoPageTranslation(context: Context) {
    private val app = context.applicationContext

    val packs: LanguagePacks = object : LanguagePacks {
        override suspend fun missingBytes(source: String, target: String): Long =
            Engine.ask(app, "Tara:TranslationMissing", pair(source, target))?.toLongOrNull()
                ?: error("The engine named no size.")

        override suspend fun download(source: String, target: String) {
            Engine.ask(app, "Tara:TranslationDownload", pair(source, target))
        }
    }

    val detecting: LanguageDetecting = object : LanguageDetecting {
        override suspend fun detect(sample: String): String? {
            if (sample.isBlank()) return null
            return Engine.ask(app, "Tara:Language", GeckoBundle().apply { putString("text", sample) })
        }
    }

    fun supports(language: String): Boolean = translationLanguageCode(language) in LANGUAGES

    /** A translator for one language pair. The engine keeps its models a while and lets them go itself. */
    fun translator(source: String, target: String): PageTextTranslating = object : PageTextTranslating {
        override suspend fun translate(text: String): String = MarkedText.translate(text) { part, html ->
            val message = pair(source, target).apply {
                putString("text", part)
                putBoolean("html", html)
            }
            Engine.ask(app, "Tara:Translate", message) ?: error("The engine did not translate.")
        }
    }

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
