package de.kjell.zencompanion

import android.app.Activity
import de.kjell.zencompanion.supporter.AppIconChoice
import de.kjell.zencompanion.supporter.AppIconSwitching
import de.kjell.zencompanion.supporter.OwnedTips
import de.kjell.zencompanion.supporter.PurchaseOutcome
import de.kjell.zencompanion.supporter.SupporterDebug
import de.kjell.zencompanion.supporter.SupporterLoadState
import de.kjell.zencompanion.supporter.SupporterNotice
import de.kjell.zencompanion.supporter.SupporterPreferences
import de.kjell.zencompanion.supporter.SupporterStore
import de.kjell.zencompanion.supporter.TipBilling
import de.kjell.zencompanion.supporter.TipBillingException
import de.kjell.zencompanion.supporter.TipOption
import de.kjell.zencompanion.supporter.TipProducts
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTipBilling : TipBilling {
    val updateFlow = MutableSharedFlow<OwnedTips>(extraBufferCapacity = 8)
    override val updates: Flow<OwnedTips> = updateFlow

    var tips: List<TipOption> = TipProducts.ids.mapIndexed { index, id ->
        TipOption(id, "${index + 1},99 €", TipProducts.defaultName(id))
    }
    var loadError: Exception? = null
    var owned = OwnedTips()
    var purchaseOutcome: PurchaseOutcome = PurchaseOutcome.Purchased
    val purchases = mutableListOf<String>()
    var ownedCalls = 0
    var ownedError: Exception? = null

    /** Runs while a purchase query is under way. */
    var duringOwnedQuery: (suspend () -> Unit)? = null

    override suspend fun loadTips(productIds: List<String>): List<TipOption> {
        loadError?.let { throw it }
        return tips
    }

    override suspend fun purchase(activity: Activity?, productId: String): PurchaseOutcome {
        purchases += productId
        return purchaseOutcome
    }

    override suspend fun ownedTips(): OwnedTips {
        ownedCalls += 1
        ownedError?.let { throw it }
        val answer = owned
        duringOwnedQuery?.invoke()
        return answer
    }
}

private class FakeIconSwitcher : AppIconSwitching {
    var current: String? = AppIconChoice.standard.id
    val requested = mutableListOf<String>()
    var failure: Exception? = null

    var singleEntry = true

    override fun currentIconId(): String? = current

    override fun hasSingleEntry(): Boolean = singleEntry

    override fun setIcon(choice: AppIconChoice) {
        failure?.let { throw it }
        singleEntry = true
        requested += choice.id
        current = choice.id
    }
}

private class FakeSupporterPreferences : SupporterPreferences {
    override var isUnlocked: Boolean = false
    override var savedIconId: String? = null
}

@OptIn(ExperimentalCoroutinesApi::class)
class SupporterStoreTests {
    private val extraIcon: AppIconChoice get() = AppIconChoice.extras[0]

    private fun store(
        billing: FakeTipBilling = FakeTipBilling(),
        switcher: FakeIconSwitcher = FakeIconSwitcher(),
        preferences: FakeSupporterPreferences = FakeSupporterPreferences(),
        allowDebug: Boolean = false,
    ) = SupporterStore(billing, switcher, preferences, allowDebug = allowDebug)

    // MARK: - Catalog

    @Test
    fun onlyThePrimaryIconIsFree() {
        assertEquals(listOf(AppIconChoice.standard), AppIconChoice.all.filter { it.isFree })
    }

    @Test
    fun everyExtraIconHasItsAliasAndPictures() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val aliases = AppIconChoice.all.map { it.alias }
        assertEquals("each icon needs its own launcher alias", aliases.size, aliases.toSet().size)
        for (choice in AppIconChoice.all) {
            val start = manifest.indexOf("android:name=\".${choice.alias}\"")
            assertTrue("missing manifest alias for ${choice.alias}", start >= 0)
            val blockStart = manifest.lastIndexOf("<activity-alias", start)
            val blockEnd = manifest.indexOf("</activity-alias>", start)
            val block = manifest.substring(blockStart, blockEnd)
            val expected = if (choice.isFree) "android:enabled=\"true\"" else "android:enabled=\"false\""
            assertTrue("${choice.alias} must have $expected", block.contains(expected))
            assertTrue("${choice.alias} needs its icon", block.contains("android:icon=\"@mipmap/"))

            assertTrue(
                "missing preview for ${choice.id}",
                File("src/main/res/drawable-nodpi/icon_preview_${choice.id}.webp").exists(),
            )
            assertTrue(
                "missing night preview for ${choice.id}",
                File("src/main/res/drawable-night-nodpi/icon_preview_${choice.id}.webp").exists(),
            )
            if (!choice.isFree) {
                assertTrue(
                    "missing adaptive icon for ${choice.id}",
                    File("src/main/res/mipmap-anydpi-v26/ic_launcher_${choice.id}.xml").exists(),
                )
                assertTrue(
                    "missing launcher foreground for ${choice.id}",
                    File("src/main/res/drawable-xxxhdpi/ic_launcher_${choice.id}_foreground.png").exists(),
                )
            }
        }
    }

    // MARK: - Locking

    @Test
    fun lockedIconIsNotApplied() = runTest {
        val switcher = FakeIconSwitcher()
        val store = store(switcher = switcher)

        val applied = store.choose(extraIcon)

        assertFalse(applied)
        assertTrue(switcher.requested.isEmpty())
    }

    @Test
    fun primaryIconCanAlwaysBeChosenBack() = runTest {
        val switcher = FakeIconSwitcher().apply { current = extraIcon.id }
        val preferences = FakeSupporterPreferences().apply { isUnlocked = true }
        val store = store(switcher = switcher, preferences = preferences)

        val applied = store.choose(AppIconChoice.standard)

        assertTrue(applied)
        assertTrue(store.applyChosenIcon())
        assertEquals(listOf(AppIconChoice.standard.id), switcher.requested)
        assertTrue(store.isCurrent(AppIconChoice.standard))
    }

    @Test
    fun anEarlierTipIsRememberedOnTheDevice() {
        val preferences = FakeSupporterPreferences().apply { isUnlocked = true }
        val store = store(preferences = preferences)

        assertFalse(store.isLocked(extraIcon))
        assertTrue(store.state.value.isSupporter)
    }

    // MARK: - Products

    @Test
    fun tipsLoadInTheOrderTheStoreReturns() = runTest {
        val billing = FakeTipBilling()
        val store = store(billing = billing)

        store.loadProducts()

        assertEquals(SupporterLoadState.READY, store.state.value.loadState)
        assertEquals(TipProducts.ids, store.state.value.tips.map { it.id })
    }

    @Test
    fun noTipsOrAFailedLoadShowsUnavailable() = runTest {
        val billing = FakeTipBilling().apply { tips = emptyList() }
        val store = store(billing = billing)

        store.loadProducts()
        assertEquals(SupporterLoadState.UNAVAILABLE, store.state.value.loadState)

        billing.loadError = TipBillingException("Google Play isn't available on this device.")
        store.loadProducts()
        assertEquals(SupporterLoadState.UNAVAILABLE, store.state.value.loadState)
    }

    // MARK: - Purchases

    @Test
    fun aTipUnlocksTheIconsAndIsRemembered() = runTest {
        val billing = FakeTipBilling()
        val preferences = FakeSupporterPreferences()
        val switcher = FakeIconSwitcher()
        val store = store(billing = billing, switcher = switcher, preferences = preferences)
        store.loadProducts()
        val smallest = store.state.value.tips.first()
        assertTrue(store.isLocked(extraIcon))

        store.purchase(null, smallest)

        assertEquals(listOf(smallest.id), billing.purchases)
        assertEquals(null, store.state.value.notice)
        assertTrue(store.state.value.isSupporter)
        assertTrue(preferences.isUnlocked)

        val applied = store.choose(extraIcon)
        assertTrue(applied)
        assertTrue("the launcher must not change while the app is open", switcher.requested.isEmpty())
        assertTrue(store.state.value.isIconPending)
        assertEquals(extraIcon.id, store.state.value.currentIconId)

        assertTrue(store.applyChosenIcon())
        assertFalse(store.state.value.isIconPending)
        assertFalse("nothing left to change", store.applyChosenIcon())
        assertEquals(listOf(extraIcon.id), switcher.requested)
        assertEquals(setOf(smallest.id), store.state.value.ownedTipIds)
    }

    @Test
    fun aPendingTipWaitsAndDoesNotUnlockYet() = runTest {
        val billing = FakeTipBilling().apply { purchaseOutcome = PurchaseOutcome.Pending }
        val store = store(billing = billing)
        store.loadProducts()

        store.purchase(null, store.state.value.tips.first())

        assertTrue(store.state.value.isAwaitingApproval)
        assertFalse(store.state.value.isSupporter)
        assertEquals(null, store.state.value.purchasingProductId)
    }

    @Test
    fun aFailedPurchaseShowsItsNotice() = runTest {
        val billing = FakeTipBilling().apply {
            purchaseOutcome = PurchaseOutcome.Failed("No internet connection. Please try again.")
        }
        val store = store(billing = billing)
        store.loadProducts()

        store.purchase(null, store.state.value.tips.first())

        assertEquals(
            SupporterNotice.Failed("No internet connection. Please try again."),
            store.state.value.notice,
        )
        assertFalse(store.state.value.isSupporter)
        assertEquals(null, store.state.value.purchasingProductId)
    }

    @Test
    fun aCancelledPurchaseSaysNothing() = runTest {
        val billing = FakeTipBilling().apply { purchaseOutcome = PurchaseOutcome.Cancelled }
        val store = store(billing = billing)
        store.loadProducts()

        store.purchase(null, store.state.value.tips.first())

        assertEquals(null, store.state.value.notice)
        assertFalse(store.state.value.isSupporter)
    }

    @Test
    fun loadProductsFindsAnEarlierTipThatTheLaunchQueryMissed() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(setOf(TipProducts.ids[3])) }
        val store = store(billing = billing)

        store.loadProducts()

        assertEquals(SupporterLoadState.READY, store.state.value.loadState)
        assertTrue(store.state.value.isSupporter)
        assertEquals(setOf(TipProducts.ids[3]), store.state.value.ownedTipIds)
    }

    // MARK: - Restore and launch

    @Test
    fun restoreFindsAnEarlierTipOnTheAccount() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(setOf(TipProducts.ids[2])) }
        val preferences = FakeSupporterPreferences()
        val store = store(billing = billing, preferences = preferences)

        store.restore()

        assertTrue(store.state.value.isSupporter)
        assertTrue(preferences.isUnlocked)
        assertEquals(null, store.state.value.notice)
        assertFalse(store.state.value.isRestoring)
        assertEquals(setOf(TipProducts.ids[2]), store.state.value.ownedTipIds)
    }

    @Test
    fun restoreWithoutATipSaysSo() = runTest {
        val store = store()

        store.restore()

        assertEquals(SupporterNotice.NothingToRestore, store.state.value.notice)
        assertFalse(store.state.value.isSupporter)
    }

    @Test
    fun restoreFailureShowsTheMessage() = runTest {
        val billing = object : FakeBillingBase() {
            override suspend fun ownedTips(): OwnedTips =
                throw TipBillingException("Google Play isn't reachable right now. Please try again.")
        }
        val store = SupporterStore(billing, FakeIconSwitcher(), FakeSupporterPreferences(), allowDebug = false)

        store.restore()

        assertEquals(
            SupporterNotice.Failed("Google Play isn't reachable right now. Please try again."),
            store.state.value.notice,
        )
    }

    @Test
    fun startFindsAnEarlierTipAndListensForCompletion() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(setOf(TipProducts.ids[1])) }
        val store = store(billing = billing)

        store.start(backgroundScope)
        runCurrent()

        assertTrue(store.state.value.isSupporter)
        assertEquals(1, billing.ownedCalls)
    }

    @Test
    fun comingBackToTheFrontFindsANewlyApprovedTip() = runTest {
        val billing = FakeTipBilling()
        val store = store(billing = billing)
        store.start(backgroundScope)
        runCurrent()
        assertFalse(store.state.value.isSupporter)

        billing.owned = OwnedTips(setOf(TipProducts.ids[0]))
        store.refreshOnResume(backgroundScope)
        runCurrent()

        assertTrue(store.state.value.isSupporter)
    }

    @Test
    fun aPurchaseUpdateFromPlayUnlocksWithoutAnotherQuery() = runTest {
        val billing = FakeTipBilling()
        val store = store(billing = billing)
        store.start(backgroundScope)
        runCurrent()

        billing.updateFlow.emit(OwnedTips(setOf(TipProducts.ids[4])))
        runCurrent()

        assertTrue(store.state.value.isSupporter)
        assertEquals(setOf(TipProducts.ids[4]), store.state.value.ownedTipIds)
    }

    @Test
    fun startPutsTheChosenIconBack() = runTest {
        val switcher = FakeIconSwitcher().apply { current = AppIconChoice.standard.id }
        val preferences = FakeSupporterPreferences().apply {
            isUnlocked = true
            savedIconId = "glow"
        }
        val store = store(switcher = switcher, preferences = preferences)

        store.start(backgroundScope)
        runCurrent()

        assertTrue("not while the app starts", switcher.requested.isEmpty())
        store.applyChosenIcon()
        assertEquals(listOf("glow"), switcher.requested)
        assertEquals("glow", store.state.value.currentIconId)
    }

    @Test
    fun aRefusedIconChangeShowsANoticeAndKeepsTheCurrentOne() = runTest {
        val switcher = FakeIconSwitcher().apply { failure = IllegalStateException("nope") }
        val preferences = FakeSupporterPreferences().apply { isUnlocked = true }
        val store = store(switcher = switcher, preferences = preferences)

        store.choose(extraIcon)

        assertFalse(store.applyChosenIcon())
        assertEquals(AppIconChoice.standard.id, store.state.value.currentIconId)
        assertEquals("tried again next time", extraIcon.id, preferences.savedIconId)
        assertTrue(store.state.value.notice is SupporterNotice.Failed)
        assertFalse(store.state.value.isIconPending)
    }

    @Test
    fun aRefundedTipCanBeGivenAgainButKeepsTheIcons() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(setOf(TipProducts.ids[0])) }
        val store = store(billing = billing)
        store.refreshOwnership()
        assertEquals(setOf(TipProducts.ids[0]), store.state.value.ownedTipIds)

        billing.owned = OwnedTips()
        store.refreshOwnership()

        assertTrue(store.state.value.ownedTipIds.isEmpty())
        assertTrue(store.state.value.isSupporter)
    }

    @Test
    fun aQueryFromBeforeATipDoesNotTakeItBack() = runTest {
        val billing = FakeTipBilling()
        val store = store(billing = billing)
        val tip = billing.tips.first()
        billing.duringOwnedQuery = { store.purchase(null, tip) }

        store.refreshOwnership()

        assertEquals(setOf(tip.id), store.state.value.ownedTipIds)
    }

    @Test
    fun anOfflineQueryChangesNothing() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(setOf(TipProducts.ids[0])) }
        val store = store(billing = billing)
        store.refreshOwnership()

        billing.ownedError = TipBillingException("offline")
        store.refreshOwnership()

        assertEquals(setOf(TipProducts.ids[0]), store.state.value.ownedTipIds)
    }

    @Test
    fun aPendingTipFoundByAQueryWaitsUntilItIsDeclined() = runTest {
        val billing = FakeTipBilling().apply { owned = OwnedTips(pendingIds = setOf(TipProducts.ids[0])) }
        val store = store(billing = billing)

        store.restore()
        assertTrue(store.state.value.isAwaitingApproval)
        assertFalse(store.state.value.isSupporter)
        assertEquals(null, store.state.value.notice)

        billing.owned = OwnedTips()
        store.refreshOwnership()
        assertFalse(store.state.value.isAwaitingApproval)
        assertFalse(store.state.value.isSupporter)
    }

    @Test
    fun leavingRepairsAnInterruptedIconChange() = runTest {
        for (saved in listOf(null, AppIconChoice.standard.id, extraIcon.id)) {
            val switcher = FakeIconSwitcher().apply { singleEntry = false }
            val preferences = FakeSupporterPreferences().apply { savedIconId = saved }
            store(switcher = switcher, preferences = preferences).applyChosenIcon()

            assertEquals("locked or unsaved falls back to the free icon", listOf(AppIconChoice.standard.id), switcher.requested)
            assertTrue(switcher.singleEntry)
        }
    }

    @Test
    fun aLockedIconIsNeverApplied() = runTest {
        val switcher = FakeIconSwitcher()
        val preferences = FakeSupporterPreferences().apply { savedIconId = "glow" }
        val store = store(switcher = switcher, preferences = preferences)

        store.start(backgroundScope)
        runCurrent()

        assertFalse(store.applyChosenIcon())
        assertTrue(switcher.requested.isEmpty())
    }

    // MARK: - Debug preview

    @Test
    fun debugPreviewExistsOnlyInTheDebugVariant() {
        // Holds for whichever variant runs: testDebugUnitTest and testReleaseUnitTest.
        assertEquals(BuildConfig.DEBUG, SupporterDebug.enabled)
        assertEquals(BuildConfig.DEBUG, SupporterDebug.previewTips.isNotEmpty())
        assertEquals(BuildConfig.DEBUG, SupporterDebug.resetLabel.isNotEmpty())
    }

    @Test
    fun debugTipUnlocksOnlyWhenDebugIsAllowed() = runTest {
        val disabled = store(allowDebug = false)
        disabled.debugTip()
        assertFalse(disabled.state.value.isSupporter)

        val preferences = FakeSupporterPreferences()
        val debug = store(preferences = preferences, allowDebug = true)
        debug.debugTip()
        assertTrue(debug.state.value.isSupporter)
        assertFalse(preferences.isUnlocked)

        debug.debugResetTip()
        assertFalse(debug.state.value.isSupporter)
        assertFalse(debug.state.value.debugUnlocked)
    }

    private open class FakeBillingBase : TipBilling {
        override val updates: Flow<OwnedTips> = MutableSharedFlow()
        override suspend fun loadTips(productIds: List<String>): List<TipOption> = emptyList()
        override suspend fun purchase(activity: Activity?, productId: String): PurchaseOutcome =
            PurchaseOutcome.Cancelled
        override suspend fun ownedTips(): OwnedTips = OwnedTips()
    }
}
