package de.kjell.zencompanion

import android.app.Activity
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode

/** Google Play as [PlayTipBillingTests] scripts it. Everything the app never calls fails loudly. */
class FakePlay(private val listener: PurchasesUpdatedListener) : BillingClient() {
    /** Null leaves the connection hanging until [finishSetup]. */
    var setupCode: Int? = BillingResponseCode.OK
    var launchCode = BillingResponseCode.OK
    var queryCode = BillingResponseCode.OK
    var products: List<ProductDetails> = emptyList()
    var owned: List<Purchase> = emptyList()

    /** Answers to the next acknowledgements; OK once used up. */
    val acknowledgeCodes = ArrayDeque<Int>()
    val acknowledged = mutableListOf<String>()
    var connections = 0
        private set

    private var state = ConnectionState.DISCONNECTED
    private var setup: BillingClientStateListener? = null

    /** What Play reports once the purchase sheet is done. */
    fun answer(code: Int, vararg purchases: Purchase) =
        listener.onPurchasesUpdated(result(code), purchases.toList().ifEmpty { null })

    fun finishSetup(code: Int) {
        state = if (code == BillingResponseCode.OK) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
        setup?.onBillingSetupFinished(result(code))
    }

    private fun result(code: Int) = BillingResult.newBuilder().setResponseCode(code).build()

    override fun getConnectionState() = state
    override fun isReady() = state == ConnectionState.CONNECTED

    override fun startConnection(listener: BillingClientStateListener) {
        connections += 1
        state = ConnectionState.CONNECTING
        setup = listener
        setupCode?.let(::finishSetup)
    }

    override fun launchBillingFlow(activity: Activity, params: BillingFlowParams) = result(launchCode)

    override fun queryPurchasesAsync(params: QueryPurchasesParams, listener: PurchasesResponseListener) =
        listener.onQueryPurchasesResponse(result(queryCode), owned)

    override fun queryProductDetailsAsync(params: QueryProductDetailsParams, listener: ProductDetailsResponseListener) =
        listener.onProductDetailsResponse(
            result(BillingResponseCode.OK),
            QueryProductDetailsResult.create(products, emptyList()),
        )

    override fun acknowledgePurchase(params: AcknowledgePurchaseParams, listener: AcknowledgePurchaseResponseListener) {
        acknowledged += params.purchaseToken
        listener.onAcknowledgePurchaseResponse(
            result(acknowledgeCodes.removeFirstOrNull() ?: BillingResponseCode.OK),
        )
    }

    private fun unused(): Nothing = error("The app does not use this call")
    override fun consumeAsync(params: ConsumeParams, listener: ConsumeResponseListener): Unit =
        error("A tip must never be consumed: it could not be restored")
    override fun endConnection() = unused()
    override fun isFeatureSupported(feature: String): BillingResult = unused()
    override fun getSupportedSubscriptionManagementActions():
        Set<SubscriptionManagementActionFlowParams.SubscriptionManagementAction> = unused()
    override fun launchSubscriptionManagementActionFlow(
        activity: Activity,
        params: SubscriptionManagementActionFlowParams,
        listener: SubscriptionManagementActionFlowResponseListener,
    ): Unit = unused()
    override fun showInAppMessages(
        activity: Activity,
        params: InAppMessageParams,
        listener: InAppMessageResponseListener,
    ): BillingResult = unused()
    override fun getBillingConfigAsync(params: GetBillingConfigParams, listener: BillingConfigResponseListener): Unit =
        unused()
    @Deprecated("Deprecated in Java")
    override fun isAlternativeBillingOnlyAvailableAsync(listener: AlternativeBillingOnlyAvailabilityListener): Unit =
        unused()
    @Deprecated("Deprecated in Java")
    override fun createAlternativeBillingOnlyReportingDetailsAsync(
        listener: AlternativeBillingOnlyReportingDetailsListener,
    ): Unit = unused()
    @Deprecated("Deprecated in Java")
    override fun showAlternativeBillingOnlyInformationDialog(
        activity: Activity,
        listener: AlternativeBillingOnlyInformationDialogListener,
    ): BillingResult = unused()
    @Deprecated("Deprecated in Java")
    override fun isExternalOfferAvailableAsync(listener: ExternalOfferAvailabilityListener): Unit = unused()
    @Deprecated("Deprecated in Java")
    override fun createExternalOfferReportingDetailsAsync(listener: ExternalOfferReportingDetailsListener): Unit =
        unused()
    @Deprecated("Deprecated in Java")
    override fun showExternalOfferInformationDialog(
        activity: Activity,
        listener: ExternalOfferInformationDialogListener,
    ): BillingResult = unused()
    override fun isBillingProgramAvailableAsync(program: Int, listener: BillingProgramAvailabilityListener): Unit =
        unused()
    override fun createBillingProgramReportingDetailsAsync(
        params: BillingProgramReportingDetailsParams,
        listener: BillingProgramReportingDetailsListener,
    ): Unit = unused()
    override fun launchExternalLink(
        activity: Activity,
        params: LaunchExternalLinkParams,
        listener: LaunchExternalLinkResponseListener,
    ): Unit = unused()
    override fun showBillingProgramInformationDialog(
        activity: Activity,
        params: BillingProgramInformationDialogParams,
        listener: BillingProgramInformationDialogListener,
    ): Unit = unused()
    override fun getBillingChoiceInfoAsync(
        params: GetBillingChoiceInfoParams,
        listener: BillingChoiceInfoResponseListener,
    ): Unit = unused()
}
