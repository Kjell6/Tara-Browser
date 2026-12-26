package de.kjell.zencompanion.supporter

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.acknowledgePurchase
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Google Play Billing behind the Support page.
 *
 * The tips are non-consumable one-time products: they stay owned on the
 * Google account, so `queryPurchasesAsync` finds an earlier tip on a new
 * phone or after a reinstall without a server of our own. (Play Billing 8
 * removed the purchase-history query, and consumed tips leave no history.)
 * Each successful purchase is acknowledged, never consumed.
 *
 * Main thread only, like the store that calls it.
 */
class PlayTipBilling internal constructor(
    /** Replaceable in tests; the app always talks to Google Play. */
    createClient: (PurchasesUpdatedListener) -> BillingClient,
) : TipBilling {
    constructor(context: Context) : this({ listener ->
        BillingClient.newBuilder(context.applicationContext)
            .setListener(listener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
            )
            .enableAutoServiceReconnection()
            .build()
    })

    private val _updates = MutableSharedFlow<OwnedTips>(extraBufferCapacity = 8)
    override val updates: Flow<OwnedTips> = _updates

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val productDetails = mutableMapOf<String, ProductDetails>()
    /** Volatile: Play may answer on a thread of its own. */
    @Volatile
    private var connectionReady = false
    private var connecting: CompletableDeferred<BillingResult>? = null
    private var openFlow: OpenFlow? = null
    private val acknowledging = mutableSetOf<String>()

    private val client: BillingClient = createClient(
        PurchasesUpdatedListener { result, purchases -> onPurchasesUpdated(result, purchases) },
    )

    /** The purchase sheet on screen, and who waits for its outcome. */
    private class OpenFlow(val productId: String) {
        val outcome = CompletableDeferred<PurchaseOutcome>()
    }

    override suspend fun loadTips(productIds: List<String>): List<TipOption> {
        ensureConnection()
        val products = productIds.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()
        val result = client.queryProductDetails(params)
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            throw TipBillingException(messageFor(result.billingResult, "Tips can't be loaded right now."))
        }
        val wanted = productIds.toSet()
        productDetails.clear()
        val loaded = mutableListOf<Pair<Long, TipOption>>()
        for (details in result.productDetailsList.orEmpty()) {
            if (details.productId !in wanted) continue
            val offer = details.oneTimePurchaseOfferDetailsList.orEmpty().firstOrNull() ?: continue
            productDetails[details.productId] = details
            // `name` is the product title without the app name; `title` carries
            // "(Tara)" appended by Play, so it is only the fallback.
            val name = details.name.takeIf { it.isNotBlank() }
                ?: details.title.takeIf { it.isNotBlank() }
                ?: TipProducts.defaultName(details.productId)
            loaded += offer.priceAmountMicros to TipOption(
                id = details.productId,
                price = offer.formattedPrice,
                name = name,
            )
        }
        return loaded.sortedBy { it.first }.map { it.second }
    }

    override suspend fun purchase(activity: Activity?, productId: String): PurchaseOutcome {
        if (activity == null) return PurchaseOutcome.Failed("The purchase couldn't be started.")
        val details = productDetails[productId]
            ?: return PurchaseOutcome.Failed("This tip isn't available right now.")
        ensureConnection()
        val offerToken = details.oneTimePurchaseOfferDetailsList.orEmpty().firstOrNull()?.offerToken
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .apply { if (!offerToken.isNullOrBlank()) setOfferToken(offerToken) }
            .build()
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
            .build()
        val flow = OpenFlow(productId)
        openFlow = flow
        return try {
            val launch = withContext(Dispatchers.Main.immediate) {
                client.launchBillingFlow(activity, params)
            }
            if (launch.responseCode == BillingClient.BillingResponseCode.OK) {
                flow.outcome.await()
            } else {
                outcomeForError(launch, productId)
            }
        } finally {
            if (openFlow === flow) openFlow = null
        }
    }

    override suspend fun ownedTips(): OwnedTips {
        ensureConnection()
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val result = client.queryPurchasesAsync(params)
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            throw TipBillingException(
                messageFor(result.billingResult, "Couldn't check for an earlier tip. Please try again."),
            )
        }
        val purchases = result.purchasesList.orEmpty()
        acknowledgePaid(purchases)
        val owned = ownedTipsIn(purchases)
        // Play can miss reporting a purchase when the connection drops while
        // its sheet is open; then this query is what ends the wait.
        openFlow?.let { flow -> outcomeIn(owned, flow.productId)?.let(flow.outcome::complete) }
        return owned
    }

    private fun outcomeIn(owned: OwnedTips, productId: String): PurchaseOutcome? = when (productId) {
        in owned.productIds -> PurchaseOutcome.Purchased
        in owned.pendingIds -> PurchaseOutcome.Pending
        else -> null
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        val flow = openFlow
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            openFlow = null
            if (flow != null) scope.launch { flow.outcome.complete(outcomeForError(result, flow.productId)) }
            return
        }
        val owned = ownedTipsIn(purchases.orEmpty())
        if (owned.productIds.isNotEmpty() || owned.hasPending) _updates.tryEmit(owned)
        acknowledgePaid(purchases.orEmpty())
        // Play also calls this for a tip from elsewhere, such as a pending one
        // approved just now; that one is not the outcome of the open sheet.
        if (flow == null) return
        val outcome = outcomeIn(owned, flow.productId)
            ?: if (purchases.isNullOrEmpty()) PurchaseOutcome.Cancelled else return
        openFlow = null
        flow.outcome.complete(outcome)
    }

    /** Only a completed payment counts as owned; a pending one unlocks nothing. */
    private fun ownedTipsIn(purchases: List<Purchase>): OwnedTips {
        fun idsIn(state: Int) =
            purchases.filter { it.purchaseState == state }.flatMap(::tipIdsOf).toSet()
        return OwnedTips(
            productIds = idsIn(Purchase.PurchaseState.PURCHASED),
            pendingIds = idsIn(Purchase.PurchaseState.PENDING),
        )
    }

    /**
     * Google refunds a tip that is not acknowledged within three days. Runs on
     * its own, so a slow connection never holds up the unlock; whatever still
     * fails is tried again with the next purchase query.
     */
    private fun acknowledgePaid(purchases: List<Purchase>) {
        for (purchase in purchases) {
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (purchase.isAcknowledged || tipIdsOf(purchase).isEmpty()) continue
            val token = purchase.purchaseToken
            if (!acknowledging.add(token)) continue
            scope.launch {
                try {
                    val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()
                    for (waitMillis in AcknowledgeWaitsMillis) {
                        delay(waitMillis)
                        val result = client.acknowledgePurchase(params)
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) break
                    }
                } finally {
                    acknowledging -= token
                }
            }
        }
    }

    private fun tipIdsOf(purchase: Purchase): List<String> =
        purchase.productsList.map { it.productId }.filter { it in TipProducts.ids }

    private suspend fun ensureConnection() {
        if (connectionReady) return
        // One attempt at a time: a second startConnection while the first is
        // still running is an error to Play. A failed attempt is not reused.
        val attempt = connecting?.takeUnless { it.isCompleted }
            ?: CompletableDeferred<BillingResult>().also { waiter ->
                connecting = waiter
                client.startConnection(
                    object : BillingClientStateListener {
                        override fun onBillingSetupFinished(billingResult: BillingResult) {
                            // Also counts when the caller has given up waiting.
                            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                                connectionReady = true
                            }
                            waiter.complete(billingResult)
                        }

                        override fun onBillingServiceDisconnected() {
                            // Only matters while connecting; afterwards the
                            // library reconnects on its own.
                            waiter.complete(
                                BillingResult.newBuilder()
                                    .setResponseCode(BillingClient.BillingResponseCode.SERVICE_DISCONNECTED)
                                    .build(),
                            )
                        }
                    },
                )
            }
        val result = withTimeoutOrNull(ConnectionTimeoutMillis) { attempt.await() }
        if (result == null) {
            if (client.connectionState != BillingClient.ConnectionState.CONNECTING) connecting = null
            throw TipBillingException(UnreachableMessage)
        }
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            throw TipBillingException(messageFor(result, UnreachableMessage))
        }
    }

    private suspend fun outcomeForError(result: BillingResult, productId: String): PurchaseOutcome =
        when (result.responseCode) {
            BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseOutcome.Cancelled
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> outcomeForAlreadyOwned(productId)
            // From the purchase sheet this is mostly a payment Google could not take.
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> PurchaseOutcome.Failed(
                "Google Play couldn't complete the purchase. Check your payment method and the Play Store app.",
            )
            else -> PurchaseOutcome.Failed(messageFor(result, PurchaseFailedMessage))
        }

    /**
     * "Already owned" can also be a payment still pending or an outdated Play
     * cache, so what is really paid for is looked up before anything unlocks.
     */
    private suspend fun outcomeForAlreadyOwned(productId: String): PurchaseOutcome {
        val owned = try {
            ownedTips()
        } catch (e: TipBillingException) {
            return PurchaseOutcome.Failed(e.message ?: PurchaseFailedMessage)
        }
        // The answer may hold other paid tips too; those unlock on their own.
        if (owned.productIds.isNotEmpty()) _updates.tryEmit(owned)
        return outcomeIn(owned, productId) ?: PurchaseOutcome.Failed(PurchaseFailedMessage)
    }

    private fun messageFor(result: BillingResult, fallback: String): String = when (result.responseCode) {
        BillingClient.BillingResponseCode.NETWORK_ERROR ->
            "No internet connection. Please try again."
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
        -> UnreachableMessage
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED,
        -> "Google Play billing isn't available on this device."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
            "This tip isn't available right now."
        else -> fallback
    }

    private companion object {
        const val ConnectionTimeoutMillis = 10_000L
        const val UnreachableMessage = "Google Play isn't reachable right now. Please try again."
        const val PurchaseFailedMessage = "The purchase couldn't be completed. Please try again."
        val AcknowledgeWaitsMillis = longArrayOf(0L, 2_000L, 10_000L, 60_000L)
    }
}
