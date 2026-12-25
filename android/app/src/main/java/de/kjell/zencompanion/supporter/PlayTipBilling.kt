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
import kotlinx.coroutines.CancellationException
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
 */
class PlayTipBilling(context: Context) : TipBilling {
    private val appContext = context.applicationContext

    private val _updates = MutableSharedFlow<OwnedTips>(extraBufferCapacity = 8)
    override val updates: Flow<OwnedTips> = _updates

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }
    private val productDetails = mutableMapOf<String, ProductDetails>()
    private var connectionReady = false
    private var connecting: CompletableDeferred<BillingResult>? = null
    private var pendingLaunch: CompletableDeferred<PurchaseOutcome>? = null

    private val client: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(
            PurchasesUpdatedListener { result, purchases ->
                onPurchasesUpdated(result, purchases)
            },
        )
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder().enableOneTimeProducts().build(),
        )
        .enableAutoServiceReconnection()
        .build()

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
            throw TipBillingException(messageFor(result.billingResult))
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
        val outcome = CompletableDeferred<PurchaseOutcome>()
        pendingLaunch = outcome
        val launch = withContext(Dispatchers.Main.immediate) {
            client.launchBillingFlow(activity, params)
        }
        if (launch.responseCode != BillingClient.BillingResponseCode.OK) {
            if (pendingLaunch === outcome) pendingLaunch = null
            return outcomeForResult(launch)
        }
        return try {
            outcome.await()
        } finally {
            if (pendingLaunch === outcome) pendingLaunch = null
        }
    }

    override suspend fun ownedTips(): OwnedTips {
        ensureConnection()
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        val result = client.queryPurchasesAsync(params)
        if (result.billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
            throw TipBillingException(messageFor(result.billingResult))
        }
        val owned = mutableSetOf<String>()
        var pending = false
        for (purchase in result.purchasesList.orEmpty()) {
            val tipIds = tipIdsOf(purchase)
            if (tipIds.isEmpty()) continue
            when (purchase.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    acknowledge(purchase)
                    owned += tipIds
                }
                Purchase.PurchaseState.PENDING -> pending = true
            }
        }
        return OwnedTips(productIds = owned, hasPending = pending)
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        val launch = pendingLaunch
        pendingLaunch = null
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            launch?.complete(outcomeForResult(result))
            return
        }
        val tipPurchases = purchases.orEmpty().filter { tipIdsOf(it).isNotEmpty() }
        val purchased = tipPurchases.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
        val pending = tipPurchases.any { it.purchaseState == Purchase.PurchaseState.PENDING }
        scope.launch {
            val ownedIds = acknowledgePurchased(purchased)
            if (ownedIds.isNotEmpty() || pending) {
                _updates.emit(OwnedTips(productIds = ownedIds, hasPending = pending))
            }
            launch?.complete(
                when {
                    ownedIds.isNotEmpty() -> PurchaseOutcome.Purchased
                    pending -> PurchaseOutcome.Pending
                    else -> PurchaseOutcome.Cancelled
                },
            )
        }
    }

    private suspend fun acknowledgePurchased(purchases: List<Purchase>): Set<String> {
        val owned = mutableSetOf<String>()
        for (purchase in purchases) {
            val tipIds = tipIdsOf(purchase)
            if (tipIds.isEmpty()) continue
            acknowledge(purchase)
            owned += tipIds
        }
        return owned
    }

    /** A failed acknowledgement leaves the paid tip owned; retries follow and the next launch retries too. */
    private suspend fun acknowledge(purchase: Purchase) {
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        val result = try {
            client.acknowledgePurchase(params)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (result?.responseCode != BillingClient.BillingResponseCode.OK) {
            scope.launch {
                for (waitMillis in AcknowledgeRetryWaitsMillis) {
                    delay(waitMillis)
                    val retry = try {
                        client.acknowledgePurchase(params)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (retry?.responseCode == BillingClient.BillingResponseCode.OK) return@launch
                }
            }
        }
    }

    private fun tipIdsOf(purchase: Purchase): List<String> =
        purchase.productsList.map { it.productId }.filter { it in TipProducts.ids }

    private suspend fun ensureConnection() {
        if (connectionReady) return
        val deferred = connecting ?: CompletableDeferred<BillingResult>().also { waiter ->
            connecting = waiter
            client.startConnection(
                object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: BillingResult) {
                        if (waiter.isActive) waiter.complete(billingResult)
                    }

                    override fun onBillingServiceDisconnected() = Unit
                },
            )
        }
        val result = try {
            withTimeoutOrNull(ConnectionTimeoutMillis) { deferred.await() }
                ?: throw TipBillingException("Google Play isn't reachable right now. Please try again.")
        } finally {
            if (connecting === deferred) connecting = null
        }
        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
            connectionReady = true
        } else {
            throw TipBillingException(messageFor(result))
        }
    }

    private fun outcomeForResult(result: BillingResult): PurchaseOutcome = when (result.responseCode) {
        BillingClient.BillingResponseCode.USER_CANCELED -> PurchaseOutcome.Cancelled
        // Already owned is a paid tip on this account: the thank-you is due.
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> PurchaseOutcome.Purchased
        else -> PurchaseOutcome.Failed(messageFor(result))
    }

    private fun messageFor(result: BillingResult): String = when (result.responseCode) {
        BillingClient.BillingResponseCode.NETWORK_ERROR ->
            "No internet connection. Please try again."
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_TIMEOUT,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
        -> "Google Play isn't reachable right now. Please try again."
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
            "Google Play billing isn't available on this device."
        BillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED ->
            "Google Play billing isn't supported on this device."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
            "This tip isn't available right now."
        else -> "The purchase couldn't be completed. Please try again."
    }

    private companion object {
        const val ConnectionTimeoutMillis = 10_000L
        val AcknowledgeRetryWaitsMillis = longArrayOf(5_000L, 30_000L)
    }
}
