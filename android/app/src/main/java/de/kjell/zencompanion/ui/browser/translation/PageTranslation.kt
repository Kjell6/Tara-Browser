package de.kjell.zencompanion.ui.browser.translation

import de.kjell.zencompanion.data.AppContextHolder
import de.kjell.zencompanion.data.TranslationSettings
import java.util.Locale

/**
 * Translating a page on the phone, the way Firefox does it: the engine reads the
 * page, runs its models and writes the text back itself. Nothing is sent to a
 * server and there is no key.
 *
 * The parts that touch a page view or the engine live in
 * `GeckoPageTranslation.kt`; the rest is plain Kotlin, so it can be tested on
 * the JVM.
 */

/** What one page's translation looks like to the menu. */
sealed interface PageTranslationState {
    data object Idle : PageTranslationState

    /** Reading the page's language and what its models still need. */
    data object Preparing : PageTranslationState

    /** The models from [sourceLang] to [targetLang] are not all here yet; [bytes] are missing, null when unknown. */
    data class NeedsDownload(
        val sourceLang: String,
        val targetLang: String,
        val bytes: Long? = null,
    ) : PageTranslationState

    data object Downloading : PageTranslationState

    data object Translating : PageTranslationState

    data object Translated : PageTranslationState

    data class Failed(val reason: PageTranslationFailure) : PageTranslationState

    /** Work is under way, so the menu shows progress and a tap goes back to the original. */
    val isBusy: Boolean
        get() = this is Preparing || this is Downloading || this is Translating
}

/** Why a page could not be translated. */
enum class PageTranslationFailure {
    /** The page already reads in the language asked for. */
    SAME_LANGUAGE,

    /** Neither the page nor its `lang` attribute named a language. */
    UNKNOWN_LANGUAGE,

    /** There is no model for one side of the pair. */
    UNSUPPORTED_PAIR,

    /** The engine or a language pack failed. */
    ENGINE,
}

/**
 * The language a page is translated into: the one chosen in Settings, or the
 * phone's own when none was. Read on every run, so a new choice applies to the
 * next page without rebuilding a page's translator.
 */
fun pageTranslationTarget(): String {
    val chosen = if (AppContextHolder.isInitialized) {
        TranslationSettings.targetLanguage(AppContextHolder.appContext)
    } else {
        // A JVM test without an Android Context keeps the phone's language.
        ""
    }
    return translationLanguageCode(chosen.ifEmpty { Locale.getDefault().toLanguageTag() })
}

/** Chinese in its older script, which reads and translates as a language of its own. */
internal const val TraditionalChinese = "zh-hant"

/**
 * "de-AT" and "DE_at" are the same language for everything translation asks.
 * One that goes by several codes gets the one its model has.
 */
internal fun translationLanguageCode(tag: String): String {
    val parts = tag.trim().lowercase(Locale.ROOT).split('-', '_')
    return when (val language = parts.first()) {
        "zh" -> if ("hans" !in parts && parts.any { it in TRADITIONAL }) TraditionalChinese else language
        "no", "nn" -> "nb"
        "iw" -> "he"
        "in" -> "id"
        "fil" -> "tl"
        else -> language
    }
}

/** The script itself, or a place that writes it. */
private val TRADITIONAL = setOf("hant", "tw", "hk", "mo")
