package de.kjell.zencompanion

import de.kjell.zencompanion.data.SiteTranslationRule
import de.kjell.zencompanion.ui.browser.translation.LanguagePacks
import de.kjell.zencompanion.ui.browser.translation.PageTranslationDownloadTimeoutMs
import de.kjell.zencompanion.ui.browser.translation.PageTranslationFailure
import de.kjell.zencompanion.ui.browser.translation.PageTranslationState
import de.kjell.zencompanion.ui.browser.translation.PageTranslationTrigger
import de.kjell.zencompanion.ui.browser.translation.PageTranslator
import de.kjell.zencompanion.ui.browser.translation.SiteRuleAction
import de.kjell.zencompanion.ui.browser.translation.TranslatingPage
import de.kjell.zencompanion.ui.browser.translation.TranslationDownloadPrompts
import de.kjell.zencompanion.ui.browser.translation.siteRuleAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The translation state machine on its own: a fake page and fake language
 * packs. The page view and the engine sit behind the interfaces, so nothing of
 * either is needed here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PageTranslatorTests {

    // MARK: - A run

    @Test
    fun aTapReadsTheLanguageAndTranslatesThePage() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { translateGate = gate }
        val translator = pageTranslator(page)

        translator.translate()
        assertEquals(PageTranslationState.Preparing, translator.state.value)
        advanceUntilIdle()
        // The spinner stays until translated text shows.
        assertEquals(PageTranslationState.Translating, translator.state.value)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(PageTranslationState.Translated, translator.state.value)
        assertEquals(1, page.reads)
        assertEquals(listOf("en" to "de"), page.runs)
        assertEquals(0, page.originals)
    }

    @Test
    fun aPageThatCannotBeReadFails() = runTest {
        val page = FakePage().apply { languageFails = true }
        val translator = pageTranslator(page)

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Failed(PageTranslationFailure.ENGINE), translator.state.value)
        assertTrue(page.runs.isEmpty())
    }

    /** The engine may only be late: a page reported as failed must not turn translated afterwards. */
    @Test
    fun aRunThatFailsIsAlsoEndedInTheEngine() = runTest {
        val page = FakePage().apply { translateFails = true }
        val translator = pageTranslator(page)

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Failed(PageTranslationFailure.ENGINE), translator.state.value)
        assertEquals(1, page.originals)
    }

    @Test
    fun anAutomaticRunThatFailsStaysQuietAndDoesNotStartOver() = runTest {
        val page = FakePage().apply { translateFails = true }
        val translator = pageTranslator(page)
        translator.autoTranslate()
        advanceUntilIdle()
        assertEquals(PageTranslationState.Idle, translator.state.value)

        // The engine loads the page again; that must not become a loop.
        translator.reset(host = "example.com")
        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
    }

    // MARK: - Show original

    @Test
    fun theOriginalStaysWhenThePageLoadsAgainForIt() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.showOriginal()
        advanceUntilIdle()
        assertEquals(1, page.originals)
        assertEquals(PageTranslationState.Idle, translator.state.value)

        translator.reset(host = "example.com")
        translator.autoTranslate()
        advanceUntilIdle()
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)

        // The document after that is a new one, and the rules apply again.
        translator.reset(host = "example.com")
        translator.autoTranslate()
        advanceUntilIdle()
        assertEquals(2, page.runs.size)
    }

    /** The new document can be here before the engine's answer is. */
    @Test
    fun theReloadMayArriveBeforeTheAnswer() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { originalGate = gate }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.showOriginal()
        advanceUntilIdle()
        translator.reset(host = "example.com")
        gate.complete(Unit)
        advanceUntilIdle()
        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    @Test
    fun cancellingWhileTheEngineStartsEndsTheRun() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { translateGate = gate }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.showOriginal()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, page.originals)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /** Without a reload the next document is another page, and the rules apply to it. */
    @Test
    fun anOriginalThatNeedsNoReloadLeavesTheNextDocumentAlone() = runTest {
        val page = FakePage().apply { reloads = false }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()
        translator.showOriginal()
        advanceUntilIdle()

        translator.reset(host = "example.com")
        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(2, page.runs.size)
    }

    @Test
    fun showOriginalKeepsTheOfferWhenItFails() = runTest {
        val page = FakePage().apply { originalFails = true }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.showOriginal()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    @Test
    fun cancellingBeforeAnythingIsTranslatedDoesNotLoadThePageAgain() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { languageGate = gate }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.showOriginal()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(0, page.originals)
        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    // MARK: - A new document

    @Test
    fun aNewDocumentIsAPlainPage() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.reset(host = "example.com")
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertEquals(0, page.originals)
    }

    /** Back brings a page up as it was left. */
    @Test
    fun aPageThatComesBackTranslatedSaysSo() = runTest {
        val page = FakePage().apply { translated = true }
        val translator = pageTranslator(page)

        translator.reset(host = "example.com")
        advanceUntilIdle()

        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    @Test
    fun aResetWhileThePageIsStillBeingReadDropsTheRun() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { languageGate = gate }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.reset()
        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    // MARK: - Language

    @Test
    fun aPageAlreadyInTheTargetLanguageIsLeftAlone() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, target = "en")

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Failed(PageTranslationFailure.SAME_LANGUAGE), translator.state.value)
        assertTrue(page.runs.isEmpty())
    }

    @Test
    fun automaticTranslationOfASameLanguagePageStaysQuiet() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, target = "en")

        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        // The page was read and judged, not skipped: the run really compared
        // the languages and stopped before the engine did anything.
        assertEquals(1, page.reads)
        assertTrue(page.runs.isEmpty())
    }

    @Test
    fun anUnknownLanguageFails() = runTest {
        val page = FakePage(null)
        val translator = pageTranslator(page)

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Failed(PageTranslationFailure.UNKNOWN_LANGUAGE), translator.state.value)
    }

    @Test
    fun aLanguageTheEngineDoesNotHaveFails() = runTest {
        val page = FakePage("xx")
        val translator = pageTranslator(
            page,
            supportsLanguage = { it != "xx" },
        )

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Failed(PageTranslationFailure.UNSUPPORTED_PAIR), translator.state.value)
    }

    // MARK: - Downloading the models

    @Test
    fun anAutomaticPageInTheBackgroundWaitsForItsTurn() = runTest {
        var active = false
        val page = FakePage()
        val translator = pageTranslator(
            page,
            packs = FakePacks(downloaded = false),
            isActive = { active },
        )

        translator.autoTranslate()
        advanceUntilIdle()
        assertTrue(page.runs.isEmpty())
        assertTrue(translator.state.value !is PageTranslationState.NeedsDownload)

        // The tab comes on screen: now the question may be asked.
        active = true
        translator.pageBecameActive(PageTranslationTrigger.RULES)
        advanceUntilIdle()

        assertEquals(
            PageTranslationState.NeedsDownload("en", "de", MISSING),
            translator.state.value,
        )
    }

    @Test
    fun anAutomaticPageCoveredByTheOverviewWaits() = runTest {
        var visible = false
        val translator = pageTranslator(
            FakePage(),
            packs = FakePacks(downloaded = false),
            isVisible = { visible },
        )

        translator.autoTranslate()
        advanceUntilIdle()
        assertTrue(translator.state.value !is PageTranslationState.NeedsDownload)

        visible = true
        translator.pageBecameActive(PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertTrue(translator.state.value is PageTranslationState.NeedsDownload)
    }

    @Test
    fun anAutomaticPageWithCachedModelsWaitsForItsTab() = runTest {
        // Both packs are here, so nothing would ask a question: the page still
        // must not translate while the reader is looking at another tab.
        var active = false
        var visible = false
        val page = FakePage()
        val translator = pageTranslator(
            page,
            packs = FakePacks(downloaded = true),
            isActive = { active },
            isVisible = { visible },
        )

        translator.autoTranslate(allowDownloadPrompt = false)
        advanceUntilIdle()
        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertTrue(page.runs.isEmpty())

        // The tab comes on screen: the run starts now.
        active = true
        visible = true
        translator.pageBecameActive(PageTranslationTrigger.RULES)
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    @Test
    fun anAutomaticRouteInABackgroundTabWaitsForItsTab() = runTest {
        var active = false
        var visible = false
        val page = FakePage()
        val translator = pageTranslator(
            page,
            packs = FakePacks(downloaded = true),
            isActive = { active },
            isVisible = { visible },
        )

        translator.routeChanged(trigger = PageTranslationTrigger.RULES, allowDownloadPrompt = false)
        advanceUntilIdle()
        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertTrue(page.runs.isEmpty())

        active = true
        visible = true
        translator.pageBecameActive(PageTranslationTrigger.RULES)
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
    }

    @Test
    fun aTapAsksForTheDownloadEvenInTheBackground() = runTest {
        val translator = pageTranslator(
            FakePage(),
            packs = FakePacks(downloaded = false),
            isActive = { false },
            isVisible = { false },
        )

        translator.translate()
        advanceUntilIdle()

        assertEquals(PageTranslationState.NeedsDownload("en", "de", MISSING), translator.state.value)
    }

    @Test
    fun aDeclinedDownloadIsNotAskedAgainAutomaticallyButAskedOnATap() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, packs = FakePacks(downloaded = false))

        translator.autoTranslate()
        advanceUntilIdle()
        assertTrue(translator.state.value is PageTranslationState.NeedsDownload)
        translator.cancelDownload()
        advanceUntilIdle()
        assertEquals(PageTranslationState.Idle, translator.state.value)

        // The automatic run was already told no for this pair: it stays quiet.
        translator.autoTranslate()
        advanceUntilIdle()
        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertTrue(translator.state.value !is PageTranslationState.NeedsDownload)

        // A tap of the reader's own always asks.
        translator.translate()
        advanceUntilIdle()
        assertTrue(translator.state.value is PageTranslationState.NeedsDownload)
    }

    @Test
    fun aDownloadWithNoNetworkEndsAsAFailedRun() = runTest {
        // The packs refuse at once when the phone has no usable network, so the
        // run ends without the long safety timeout ever coming into play.
        val page = FakePage()
        val packs = FakePacks(downloaded = false, downloadFails = true)
        val translator = pageTranslator(page, packs = packs)
        translator.translate()
        advanceUntilIdle()

        translator.confirmDownload()
        advanceUntilIdle()

        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Failed(PageTranslationFailure.ENGINE), translator.state.value)
        assertEquals(0, page.originals)
    }

    @Test
    fun aDownloadThatNeverCompletesEndsAsAFailedRun() = runTest {
        // A download can stay pending for ever: the run
        // must end anyway, and the page must be left alone.
        val packs = FakePacks(downloaded = false, downloadGate = CompletableDeferred())
        val page = FakePage()
        val translator = pageTranslator(
            page,
            packs = packs,
            downloadTimeoutMs = 15_000L,
        )
        translator.translate()
        advanceUntilIdle()

        translator.confirmDownload()
        advanceUntilIdle()

        assertEquals(listOf("en" to "de"), packs.downloads)
        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Failed(PageTranslationFailure.ENGINE), translator.state.value)
        assertEquals(0, page.originals)
    }

    @Test
    fun confirmingTheDownloadStartsTheRun() = runTest {
        val page = FakePage()
        val packs = FakePacks(downloaded = false)
        val translator = pageTranslator(page, packs = packs)
        translator.translate()
        advanceUntilIdle()

        translator.confirmDownload()
        advanceUntilIdle()

        assertEquals(listOf("en" to "de"), packs.downloads)
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    @Test
    fun aDownloadThatEndsAfterItsRunStartsNothing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage()
        val packs = FakePacks(downloaded = false, downloadGate = gate)
        val translator = pageTranslator(page, packs = packs)
        translator.translate()
        advanceUntilIdle()

        translator.confirmDownload()
        advanceUntilIdle()
        assertEquals(listOf("en" to "de"), packs.downloads)

        // Show original ends the run while its pack is still coming in.
        translator.showOriginal()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("en" to "de"), packs.downloads)
        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    @Test
    fun cancellingTheDownloadLeavesThePageAlone() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, packs = FakePacks(downloaded = false))
        translator.translate()
        advanceUntilIdle()

        translator.cancelDownload()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertEquals(0, page.originals)
        assertTrue(page.runs.isEmpty())
    }

    /** An automatic question the site no longer allows is taken back, not asked. */
    @Test
    fun aNeverSiteWithdrawsItsAutomaticDownloadQuestion() = runTest {
        var rule = SiteTranslationRule.DEFAULT
        val page = FakePage()
        val packs = FakePacks(downloaded = false)
        val translator = pageTranslator(page, packs = packs, currentSiteRule = { rule })

        translator.autoTranslate()
        advanceUntilIdle()
        assertEquals(PageTranslationState.NeedsDownload("en", "de", MISSING), translator.state.value)

        // Another page marks the site "Never" while this page's question waits.
        rule = SiteTranslationRule.NEVER
        translator.revalidateDownloadPrompt()
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        // A tap on the withdrawn question downloads nothing.
        translator.confirmDownload()
        advanceUntilIdle()
        assertTrue(packs.downloads.isEmpty())
        assertTrue(page.runs.isEmpty())
    }

    /** The reader's own question is theirs to finish, whatever the site says. */
    @Test
    fun theReadersOwnDownloadQuestionStaysWhenTheSiteSaysNever() = runTest {
        var rule = SiteTranslationRule.DEFAULT
        val page = FakePage()
        val packs = FakePacks(downloaded = false)
        val translator = pageTranslator(page, packs = packs, currentSiteRule = { rule })

        translator.translate()
        advanceUntilIdle()
        rule = SiteTranslationRule.NEVER
        translator.revalidateDownloadPrompt()
        advanceUntilIdle()

        assertTrue(translator.state.value is PageTranslationState.NeedsDownload)
        translator.confirmDownload()
        advanceUntilIdle()

        assertEquals(listOf("en" to "de"), packs.downloads)
    }

    // MARK: - Site rules

    @Test
    fun aPickedSiteRuleActsOnTheOpenPage() {
        assertEquals(SiteRuleAction.TRANSLATE, siteRuleAction(SiteTranslationRule.ALWAYS, PageTranslationState.Idle))
        assertEquals(SiteRuleAction.NONE, siteRuleAction(SiteTranslationRule.ALWAYS, PageTranslationState.Translating))
        assertEquals(SiteRuleAction.NONE, siteRuleAction(SiteTranslationRule.ALWAYS, PageTranslationState.Translated))
        assertEquals(
            SiteRuleAction.SHOW_ORIGINAL,
            siteRuleAction(SiteTranslationRule.NEVER, PageTranslationState.Translating),
        )
        assertEquals(SiteRuleAction.NONE, siteRuleAction(SiteTranslationRule.NEVER, PageTranslationState.Idle))
        assertEquals(SiteRuleAction.NONE, siteRuleAction(SiteTranslationRule.DEFAULT, PageTranslationState.Idle))
    }

    @Test
    fun anAutomaticRunStopsWhenTheSiteSaysNeverWhileItReads() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { languageGate = gate }
        var rule = SiteTranslationRule.DEFAULT
        val translator = pageTranslator(page, currentSiteRule = { rule })

        translator.autoTranslate()
        advanceUntilIdle()
        rule = SiteTranslationRule.NEVER
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertTrue(page.runs.isEmpty())
    }

    @Test
    fun aTapStillTranslatesWhileTheSiteSaysNever() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, currentSiteRule = { SiteTranslationRule.NEVER })

        translator.translate()
        advanceUntilIdle()

        assertEquals(listOf("en" to "de"), page.runs)
    }

    // MARK: - Automatic translation

    @Test
    fun automaticTranslationStaysOffAfterTheOriginalWasShown() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()
        translator.showOriginal()
        advanceUntilIdle()

        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    @Test
    fun automaticTranslationRunsOnlyFromIdle() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)
        translator.autoTranslate()
        advanceUntilIdle()

        translator.autoTranslate()
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    @Test
    fun aRouteInsideAnIdlePageStartsAFreshRun() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)

        translator.routeChanged(trigger = null)
        advanceUntilIdle()
        assertTrue(page.runs.isEmpty())

        translator.routeChanged(trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertEquals(1, page.runs.size)
    }

    // MARK: - Within a site

    /** Only a page that was really translated makes the tab remember the site. */
    @Test
    fun onlyAFinishedRunRemembersTheSite() = runTest {
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { translateGate = gate }
        val translator = pageTranslator(page)
        fun next() = translator.autoTrigger(
            SiteTranslationRule.DEFAULT,
            autoEnabled = false,
            url = "https://example.com/next",
        )
        translator.translate()
        advanceUntilIdle()
        assertNull(next())

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(PageTranslationTrigger.REMEMBERED_SITE, next())
    }

    @Test
    fun aRunThatFailedDoesNotRememberTheSite() = runTest {
        val translator = pageTranslator(FakePage().apply { translateFails = true })
        translator.translate()
        advanceUntilIdle()

        assertNull(
            translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://example.com/next"),
        )
    }

    /**
     * "Always translate" picked in the site's settings translates the open page,
     * but the rule carries the site, not the tab: set back to Default, the next
     * page stays as it is.
     */
    @Test
    fun aRuleFromTheSiteSettingsDoesNotRememberTheSite() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })
        translator.translateFromRule()
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"))
    }

    /**
     * A run the settings switch or the site's "Always translate" rule started
     * translates the page but does not make the tab continue by itself: with
     * automatic translation off, the site's next document stays as it is.
     */
    @Test
    fun anAutomaticRunDoesNotRememberTheSite() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })

        translator.autoTranslate()
        advanceUntilIdle()

        translator.reset(host = host)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"))
    }

    /** A reload, Back or a link after a translation translates itself, as Safari does. */
    @Test
    fun aNewDocumentOfTheTranslatedSiteStartsOnItsOwn() = runTest {
        val host = "nl.wikipedia.org"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })

        translator.translate()
        advanceUntilIdle()
        assertEquals(PageTranslationState.Translated, translator.state.value)

        translator.reset(host = host)
        assertEquals(PageTranslationState.Idle, translator.state.value)
        // The site's rule is Default and the switch in Settings is off: only the
        // page the reader translated makes this run one of its own.
        assertEquals(
            PageTranslationTrigger.REMEMBERED_SITE,
            translator.autoTrigger(
                SiteTranslationRule.DEFAULT,
                autoEnabled = false,
                url = "https://nl.wikipedia.org/wiki/Amsterdam",
            ),
        )

        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        assertEquals(2, page.runs.size)
        assertEquals(PageTranslationState.Translated, translator.state.value)
        // A translation that continues the site keeps doing so for the page
        // after it.
        translator.reset(host = host)
        assertEquals(
            PageTranslationTrigger.REMEMBERED_SITE,
            translator.autoTrigger(
                SiteTranslationRule.DEFAULT,
                autoEnabled = false,
                url = "https://nl.wikipedia.org/wiki/Utrecht",
            ),
        )
    }

    /** A site rule of its own still wins over the tab's memory of a site. */
    @Test
    fun theSitesOwnRulesBeatTheTabsMemory() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        assertEquals(
            PageTranslationTrigger.RULES,
            translator.autoTrigger(SiteTranslationRule.ALWAYS, autoEnabled = false, url = "https://example.com/next"),
        )
        assertNull(translator.autoTrigger(SiteTranslationRule.NEVER, autoEnabled = true, url = "https://example.com/next"))
    }

    /** The site's other languages are not the tab's to translate on its own. */
    @Test
    fun aPageOfTheSameSiteInAnotherLanguageStaysAlone() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(
            page,
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        page.lang = "fr"
        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        // Read and judged, then left alone without a word.
        assertEquals(2, page.reads)
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /** A subdomain is another site: nl. and de.wikipedia.org are not one site. */
    @Test
    fun anotherSubdomainIsAnotherSite() = runTest {
        val page = FakePage()
        var host = "nl.wikipedia.org"
        val translator = pageTranslator(page, siteHost = { host })
        translator.translate()
        advanceUntilIdle()

        host = "de.wikipedia.org"
        translator.reset(host = host)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/wiki/Berlin"))
        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        assertEquals(1, page.runs.size)

        // Leaving the site ended its memory: coming back is a new visit.
        host = "nl.wikipedia.org"
        translator.reset(host = host)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/wiki/Utrecht"))
        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /** Show original is the reader saying no to this site's pages, not just this one. */
    @Test
    fun showingTheOriginalEndsTheSitesMemory() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })
        translator.translate()
        advanceUntilIdle()
        translator.showOriginal()
        advanceUntilIdle()

        translator.reset(host = host)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"))
        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /** A site marked "Never" is no longer the tab's to translate by itself. */
    @Test
    fun aSiteMarkedNeverIsNoLongerTheTabsToTranslate() = runTest {
        val host = "example.com"
        val page = FakePage()
        val translator = pageTranslator(page, siteHost = { host })
        translator.translate()
        advanceUntilIdle()
        assertEquals(
            PageTranslationTrigger.REMEMBERED_SITE,
            translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"),
        )

        // Another rule leaves the memory alone.
        translator.siteRuleChanged(SiteTranslationRule.ALWAYS)
        assertEquals(
            PageTranslationTrigger.REMEMBERED_SITE,
            translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"),
        )

        translator.siteRuleChanged(SiteTranslationRule.NEVER)
        assertNull(translator.autoTrigger(SiteTranslationRule.DEFAULT, autoEnabled = false, url = "https://$host/next"))
    }

    /** The same run has to keep its reason when it waits for its tab. */
    @Test
    fun aRememberedSiteStillChecksTheLanguageAfterWaitingForTheTab() = runTest {
        val host = "example.com"
        val page = FakePage()
        var active = false
        val translator = pageTranslator(
            page,
            isActive = { active },
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        assertEquals(1, page.runs.size)
        translator.reset(host = host)

        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        // Read, then put on hold: only the active tab may translate itself.
        assertEquals(2, page.reads)
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)

        // French by the time it comes on screen: the run that resumes still has
        // to be the site's own, not the rules'.
        page.lang = "fr"
        active = true
        translator.pageBecameActive(PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        assertEquals(3, page.reads)
        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /** The rules are read again when the tab comes back, not replayed. */
    @Test
    fun aWaitingRunTakesTheRulesAsTheyAreWhenTheTabComesBack() = runTest {
        val host = "example.com"
        var rule = SiteTranslationRule.ALWAYS
        var active = false
        val page = FakePage()
        val translator = pageTranslator(
            page,
            isActive = { active },
            currentSiteRule = { rule },
            siteHost = { host },
        )
        // The reader translated a page of this site in this tab before.
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        // "Always" asks for the next document, but its tab is in the background.
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertEquals(1, page.runs.size)

        // The reader sets the site back to Default while the page waits. The
        // rules are read again, so the site's own memory is what applies now.
        rule = SiteTranslationRule.DEFAULT
        active = true
        translator.pageBecameActive(PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        assertEquals(2, page.runs.size)
        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    /** A rule that no longer applies leaves the waiting page alone. */
    @Test
    fun aWaitingRunStopsWhenNoRuleAppliesAnyMore() = runTest {
        var active = false
        val page = FakePage()
        val translator = pageTranslator(page, isActive = { active })
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertTrue(page.runs.isEmpty())

        active = true
        translator.pageBecameActive(null)
        advanceUntilIdle()

        assertTrue(page.runs.isEmpty())
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /**
     * A run still being read is the same waiting page: the reader may set the
     * site back to Default before preparation needs the screen, and then the
     * run that was only waiting for its tab must not translate or ask for a
     * download after all.
     */
    @Test
    fun aRunStillBeingReadEndsWhenTheRulesStopAskingForIt() = runTest {
        var active = false
        var rule = SiteTranslationRule.ALWAYS
        val gate = CompletableDeferred<Unit>()
        val page = FakePage().apply { languageGate = gate }
        val packs = FakePacks(downloaded = false)
        val translator = pageTranslator(
            page,
            packs = packs,
            isActive = { active },
            currentSiteRule = { rule },
        )

        // The site says "Always", but its tab is in the background, so the run
        // may not ask for a download yet and is still being read.
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertEquals(PageTranslationState.Preparing, translator.state.value)

        // The reader sets the site back to Default while the page waits, and
        // the tab comes on screen with nothing asking for it any more.
        rule = SiteTranslationRule.DEFAULT
        active = true
        translator.pageBecameActive(null)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertTrue(page.runs.isEmpty())
        assertTrue(packs.downloads.isEmpty())
    }

    /** The site's own memory still checks the page's language after waiting. */
    @Test
    fun aWaitingRunOfAnotherLanguageStaysAlone() = runTest {
        val host = "example.com"
        var active = false
        val page = FakePage()
        val translator = pageTranslator(
            page,
            isActive = { active },
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        assertEquals(1, page.runs.size)

        page.lang = "fr"
        active = true
        translator.pageBecameActive(PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()

        assertEquals(1, page.runs.size)
        assertEquals(PageTranslationState.Idle, translator.state.value)
    }

    /**
     * A rule started a French page of a site the tab remembers in English; the
     * reader set the site back to Default while the packs were checked, so on
     * return only the tab's memory asks for the page, and it only carries
     * English.
     */
    @Test
    fun aRuleRunThatTheMemoryTakesOverKeepsTheLanguageCheck() = runTest {
        val host = "example.com"
        var active = false
        val gate = CompletableDeferred<Unit>()
        val page = FakePage()
        val packs = FakePacks(downloaded = true)
        val translator = pageTranslator(
            page,
            packs = packs,
            isActive = { active },
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        page.lang = "fr"
        page.languageGate = gate
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertEquals(PageTranslationState.Preparing, translator.state.value)

        active = true
        translator.pageBecameActive(PageTranslationTrigger.REMEMBERED_SITE)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertEquals(1, page.runs.size)
        assertTrue(packs.downloads.isEmpty())
    }

    /** The same takeover, while the packs are checked: the later check catches it. */
    @Test
    fun aTakeoverDuringThePackCheckKeepsTheLanguageCheck() = runTest {
        val host = "example.com"
        var active = false
        val page = FakePage()
        val packs = FakePacks(downloaded = true)
        val translator = pageTranslator(
            page,
            packs = packs,
            isActive = { active },
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        page.lang = "fr"
        val gate = CompletableDeferred<Unit>()
        packs.checkGate = gate
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.RULES)
        advanceUntilIdle()
        assertTrue(packs.checking)

        active = true
        translator.pageBecameActive(PageTranslationTrigger.REMEMBERED_SITE)
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(PageTranslationState.Idle, translator.state.value)
        assertEquals(1, page.runs.size)
        assertTrue(packs.downloads.isEmpty())
    }

    /**
     * The reverse: the tab's memory started a run and the site's rule asks
     * for the page when its tab comes on screen. The rule translates it, but
     * the tab keeps the language the reader translated the site in.
     */
    @Test
    fun aRuleTakeoverDoesNotReplaceTheRememberedLanguage() = runTest {
        val host = "example.com"
        var active = false
        val gate = CompletableDeferred<Unit>()
        val page = FakePage()
        val translator = pageTranslator(
            page,
            isActive = { active },
            siteHost = { host },
        )
        translator.translate()
        advanceUntilIdle()
        translator.reset(host = host)

        page.lang = "fr"
        page.languageGate = gate
        translator.autoTranslate(allowDownloadPrompt = false, trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        active = true
        translator.pageBecameActive(PageTranslationTrigger.RULES)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, page.runs.size)

        // Back to an English page of the site with no rule asking: the tab's
        // memory still carries English.
        translator.reset(host = host)
        page.lang = "en"
        translator.autoTranslate(trigger = PageTranslationTrigger.REMEMBERED_SITE)
        advanceUntilIdle()
        assertEquals(3, page.runs.size)
    }

    // MARK: - Find on page

    @Test
    fun findOpenedOnATranslatedPageTranslatesTheWholePage() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.findInPageOpened()
        advanceUntilIdle()

        assertEquals(1, page.wholePages)
    }

    /** The find bar may be open before the reader starts translating. */
    @Test
    fun aFindBarAlreadyOpenTranslatesTheWholePageToo() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page, isFinding = { true })

        translator.translate()
        advanceUntilIdle()

        // Told before the run, the engine would not have listened.
        assertEquals(listOf("translate", "translateAll"), page.asked)
    }

    @Test
    fun findOpenedOnAnIdlePageAsksForNothing() = runTest {
        val page = FakePage()
        val translator = pageTranslator(page)

        translator.findInPageOpened()
        advanceUntilIdle()

        assertEquals(0, page.wholePages)
    }

    /** The whole page is a convenience: without it the page is still translated. */
    @Test
    fun aWholePageThatFailsLeavesThePageTranslated() = runTest {
        val page = FakePage().apply { wholePageFails = true }
        val translator = pageTranslator(page)
        translator.translate()
        advanceUntilIdle()

        translator.findInPageOpened()
        advanceUntilIdle()

        assertEquals(1, page.wholePages)
        assertEquals(PageTranslationState.Translated, translator.state.value)
    }

    // MARK: - Fakes

    private fun TestScope.pageTranslator(
        page: TranslatingPage,
        packs: LanguagePacks = FakePacks(),
        target: String = "de",
        supportsLanguage: (String) -> Boolean = { true },
        isActive: () -> Boolean = { true },
        isVisible: () -> Boolean = { true },
        currentSiteRule: () -> SiteTranslationRule = { SiteTranslationRule.DEFAULT },
        siteHost: () -> String? = { "example.com" },
        isFinding: () -> Boolean = { false },
        downloadTimeoutMs: Long = PageTranslationDownloadTimeoutMs,
    ): PageTranslator = PageTranslator(
        scope = CoroutineScope(StandardTestDispatcher(testScheduler)),
        page = page,
        packs = packs,
        supportsLanguage = supportsLanguage,
        targetLanguage = { target },
        isActive = isActive,
        isVisible = isVisible,
        currentSiteRule = currentSiteRule,
        siteHost = siteHost,
        isFinding = isFinding,
        automaticDownloads = TranslationDownloadPrompts(),
        downloadTimeoutMs = downloadTimeoutMs,
    )

    /** Answers as the engine does, and counts what it was asked. */
    private class FakePage(var lang: String? = "en") : TranslatingPage {
        var reads = 0
        val runs = mutableListOf<Pair<String, String>>()
        var originals = 0
        var wholePages = 0
        val asked = mutableListOf<String>()

        var languageFails = false
        var translateFails = false
        var originalFails = false
        var wholePageFails = false
        var reloads = true
        var translated = false

        /** Each holds its answer open, so a test can act meanwhile. */
        var languageGate: CompletableDeferred<Unit>? = null
        var translateGate: CompletableDeferred<Unit>? = null
        var originalGate: CompletableDeferred<Unit>? = null

        override suspend fun language(): String? {
            reads++
            languageGate?.await()
            if (languageFails) error("the page is gone")
            return lang
        }

        override suspend fun translate(source: String, target: String) {
            asked += "translate"
            runs += source to target
            translateGate?.await()
            if (translateFails) error("engine down")
        }

        override suspend fun isTranslated(): Boolean = translated

        override suspend fun translateAll() {
            asked += "translateAll"
            wholePages++
            if (wholePageFails) error("the page is gone")
        }

        override suspend fun showOriginal(): Boolean {
            originals++
            originalGate?.await()
            if (originalFails) error("the page is gone")
            return reloads
        }
    }

    private companion object {
        const val MISSING = 48_000_000L
    }

    private class FakePacks(
        private val downloaded: Boolean = true,
        /** Holds the download open, so a test can end the run. */
        private val downloadGate: CompletableDeferred<Unit>? = null,
        /** Refuses at once, as the packs do on a phone with no usable network. */
        private val downloadFails: Boolean = false,
    ) : LanguagePacks {
        val downloads = mutableListOf<Pair<String, String>>()

        /** Holds the next check open, so a test can change things meanwhile. */
        var checkGate: CompletableDeferred<Unit>? = null
        var checking = false

        override suspend fun missingBytes(source: String, target: String): Long {
            checkGate?.let { gate ->
                checkGate = null
                checking = true
                gate.await()
                checking = false
            }
            return if (downloaded) 0 else MISSING
        }

        override suspend fun download(source: String, target: String) {
            downloads += source to target
            if (downloadFails) error("no usable network")
            downloadGate?.await()
        }
    }
}
