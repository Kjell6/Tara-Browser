package de.kjell.zencompanion

import android.app.Activity
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode
import de.kjell.zencompanion.supporter.PlayTipBilling
import de.kjell.zencompanion.supporter.OwnedTips
import de.kjell.zencompanion.supporter.PurchaseOutcome
import de.kjell.zencompanion.supporter.TipBillingException
import de.kjell.zencompanion.supporter.TipProducts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** The real [PlayTipBilling] against a scripted Google Play. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayTipBillingTests {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var play: FakePlay
    private lateinit var billing: PlayTipBilling

    private val first = TipProducts.ids[0]
    private val second = TipProducts.ids[1]

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        billing = PlayTipBilling { listener -> FakePlay(listener).also { play = it } }
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    // MARK: - Purchase outcomes

    @Test
    fun aPaidTipIsPurchasedAndAcknowledged() = runTest(dispatcher) {
        val outcome = buy(first) { play.answer(BillingResponseCode.OK, purchase(first)) }

        assertEquals(PurchaseOutcome.Purchased, outcome)
        assertEquals(listOf("token-$first"), play.acknowledged)
    }

    @Test
    fun aPendingTipIsNeitherPurchasedNorAcknowledged() = runTest(dispatcher) {
        val outcome = buy(first) { play.answer(BillingResponseCode.OK, purchase(first, pending = true)) }
        advanceUntilIdle()

        assertEquals(PurchaseOutcome.Pending, outcome)
        assertTrue(play.acknowledged.isEmpty())
    }

    @Test
    fun cancellingAndFailingUnlockNothing() = runTest(dispatcher) {
        assertEquals(PurchaseOutcome.Cancelled, buy(first) { play.answer(BillingResponseCode.USER_CANCELED) })
        for (code in listOf(
            BillingResponseCode.ERROR,
            BillingResponseCode.NETWORK_ERROR,
            BillingResponseCode.BILLING_UNAVAILABLE,
            BillingResponseCode.ITEM_UNAVAILABLE,
            BillingResponseCode.DEVELOPER_ERROR,
        )) {
            assertTrue("code $code", buy(first) { play.answer(code) } is PurchaseOutcome.Failed)
        }
        play.launchCode = BillingResponseCode.SERVICE_DISCONNECTED
        assertTrue(buy(first) {} is PurchaseOutcome.Failed)
    }

    @Test
    fun alreadyOwnedUnlocksOnlyWhatIsReallyPaid() = runTest(dispatcher) {
        play.owned = listOf(purchase(first, pending = true))
        assertEquals(PurchaseOutcome.Pending, buy(first) { play.answer(BillingResponseCode.ITEM_ALREADY_OWNED) })

        play.owned = emptyList()
        assertTrue(buy(first) { play.answer(BillingResponseCode.ITEM_ALREADY_OWNED) } is PurchaseOutcome.Failed)

        play.owned = listOf(purchase(first))
        assertEquals(PurchaseOutcome.Purchased, buy(first) { play.answer(BillingResponseCode.ITEM_ALREADY_OWNED) })
    }

    @Test
    fun anotherTipApprovedMeanwhileIsNotTheOutcomeOfThisOne() = runTest(dispatcher) {
        val updates = mutableListOf<OwnedTips>()
        backgroundScope.launch(dispatcher) { billing.updates.collect { updates += it } }

        val outcome = buy(second) {
            play.answer(BillingResponseCode.OK, purchase(first))
            play.answer(BillingResponseCode.USER_CANCELED)
        }

        assertEquals(PurchaseOutcome.Cancelled, outcome)
        assertEquals(listOf(OwnedTips(productIds = setOf(first))), updates)
        assertEquals(listOf("token-$first"), play.acknowledged)
    }

    @Test
    fun aPurchasePlayNeverReportedEndsWithTheNextQuery() = runTest(dispatcher) {
        play.owned = listOf(purchase(first))
        val outcome = buy(first) { launch { billing.ownedTips() } }
        assertEquals(PurchaseOutcome.Purchased, outcome)
    }

    @Test
    fun aQueryWithoutTheTipLeavesTheSheetOpen() = runTest(dispatcher) {
        play.owned = listOf(purchase(second))
        play.products = listOf(product(first))
        billing.loadTips(listOf(first))
        val outcome = async { billing.purchase(Activity(), first) }
        billing.ownedTips()
        runCurrent()
        assertFalse(outcome.isCompleted)

        play.answer(BillingResponseCode.USER_CANCELED)
        assertEquals(PurchaseOutcome.Cancelled, outcome.await())
    }

    @Test
    fun anotherPaidTipFoundForAPendingOneIsReported() = runTest(dispatcher) {
        val updates = mutableListOf<OwnedTips>()
        backgroundScope.launch(dispatcher) { billing.updates.collect { updates += it } }
        play.owned = listOf(purchase(first, pending = true), purchase(second))

        val outcome = buy(first) { play.answer(BillingResponseCode.ITEM_ALREADY_OWNED) }

        assertEquals(PurchaseOutcome.Pending, outcome)
        assertEquals(listOf(OwnedTips(setOf(second), setOf(first))), updates)
    }

    // MARK: - Owned tips

    @Test
    fun theQueryTellsPaidFromPendingAndIgnoresOtherProducts() = runTest(dispatcher) {
        play.owned = listOf(purchase(first), purchase(second, pending = true), purchase("something.else"))

        assertEquals(OwnedTips(setOf(first), setOf(second)), billing.ownedTips())
        assertEquals(listOf("token-$first"), play.acknowledged)
    }

    @Test
    fun anAcknowledgedTipIsNotAcknowledgedAgain() = runTest(dispatcher) {
        play.owned = listOf(purchase(first, acknowledged = true))

        assertEquals(setOf(first), billing.ownedTips().productIds)
        assertTrue(play.acknowledged.isEmpty())
    }

    @Test
    fun aFailedAcknowledgementIsRetriedWithoutHoldingUpTheUnlock() = runTest(dispatcher) {
        play.owned = listOf(purchase(first))
        play.acknowledgeCodes += listOf(BillingResponseCode.NETWORK_ERROR, BillingResponseCode.ERROR)

        assertEquals(setOf(first), billing.ownedTips().productIds)
        assertEquals(1, play.acknowledged.size)
        billing.ownedTips()
        assertEquals("one attempt per tip at a time", 1, play.acknowledged.size)

        advanceUntilIdle()
        assertEquals(3, play.acknowledged.size)
    }

    @Test
    fun aFailedQueryIsAnErrorNotAnEmptyAnswer() = runTest(dispatcher) {
        play.queryCode = BillingResponseCode.ERROR
        assertFails("Couldn't check for an earlier tip. Please try again.") { billing.ownedTips() }
    }

    // MARK: - Connection

    @Test
    fun aFailedConnectionIsTriedAgainNextTime() = runTest(dispatcher) {
        play.setupCode = BillingResponseCode.BILLING_UNAVAILABLE
        assertFails("Google Play billing isn't available on this device.") { billing.ownedTips() }

        play.setupCode = BillingResponseCode.OK
        play.owned = listOf(purchase(first))
        assertEquals(setOf(first), billing.ownedTips().productIds)
        billing.ownedTips()
        assertEquals("a working connection is kept", 2, play.connections)
    }

    @Test
    fun aSlowConnectionIsSharedAndNotStartedTwice() = runTest(dispatcher) {
        play.setupCode = null
        play.owned = listOf(purchase(first))
        assertFails("Google Play isn't reachable right now. Please try again.") { billing.ownedTips() }

        val waiting = async { billing.ownedTips() }
        runCurrent()
        assertEquals(1, play.connections)
        play.finishSetup(BillingResponseCode.OK)
        assertEquals(setOf(first), waiting.await().productIds)
    }

    // MARK: - Helpers

    private suspend fun TestScope.buy(id: String, during: () -> Unit): PurchaseOutcome {
        play.products = TipProducts.ids.map { product(it) }
        billing.loadTips(TipProducts.ids)
        val outcome = async { billing.purchase(Activity(), id) }
        runCurrent()
        during()
        runCurrent()
        return outcome.await()
    }

    private suspend fun assertFails(message: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: TipBillingException) {
            assertEquals(message, e.message)
            return
        }
        fail("expected: $message")
    }

    /** As Play writes it: state 4 is pending, anything else is paid. */
    private fun purchase(id: String, pending: Boolean = false, acknowledged: Boolean = false) = Purchase(
        JSONObject()
            .put("productIds", org.json.JSONArray(listOf(id)))
            .put("purchaseToken", "token-$id")
            .put("purchaseState", if (pending) 4 else 0)
            .put("acknowledged", acknowledged)
            .toString(),
        "signature",
    )

    private fun product(id: String): ProductDetails {
        val offer = JSONObject()
            .put("formattedPrice", "1,99 €")
            .put("priceAmountMicros", 1_990_000L)
            .put("priceCurrencyCode", "EUR")
            .put("offerIdToken", "offer-$id")
        val json = JSONObject()
            .put("productId", id)
            .put("type", "inapp")
            .put("title", "Tip (Tara)")
            .put("name", "Tip")
            .put("oneTimePurchaseOfferDetails", offer)
            .put("oneTimePurchaseOfferDetailsList", org.json.JSONArray(listOf(offer)))
        val constructor = ProductDetails::class.java.declaredConstructors
            .first { it.parameterTypes.contentEquals(arrayOf(String::class.java)) }
        constructor.isAccessible = true
        return constructor.newInstance(json.toString()) as ProductDetails
    }
}
