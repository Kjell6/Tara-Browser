package de.kjell.zencompanion.supporter

import android.app.Activity
import kotlinx.coroutines.flow.Flow

/** One tip tier shown on the Support page. */
data class TipOption(
    val id: String,
    val price: String,
    val name: String,
)

/** Tips paid for on this Google account, and those whose payment is still pending. */
data class OwnedTips(
    val productIds: Set<String> = emptySet(),
    val pendingIds: Set<String> = emptySet(),
) {
    val hasPending: Boolean get() = pendingIds.isNotEmpty()
}

sealed interface PurchaseOutcome {
    data object Purchased : PurchaseOutcome
    data object Pending : PurchaseOutcome
    data object Cancelled : PurchaseOutcome
    data class Failed(val message: String) : PurchaseOutcome
}

/** User-facing text for a failed Play Billing operation. */
class TipBillingException(message: String) : Exception(message)

/**
 * The Play Billing calls behind the Support page. Kept behind an interface so
 * the store's rules can be tested on the JVM without Play services.
 */
interface TipBilling {
    /** Loads the localized one-time products, cheapest first. Throws [TipBillingException]. */
    suspend fun loadTips(productIds: List<String>): List<TipOption>

    /**
     * Opens Play's purchase flow for [productId] and returns once the flow has
     * an outcome. Non-consumable tips stay owned; a successful purchase is
     * acknowledged here.
     */
    suspend fun purchase(activity: Activity?, productId: String): PurchaseOutcome

    /** Owned tips on this account, acknowledging any that still need it. */
    suspend fun ownedTips(): OwnedTips

    /** Purchases that complete while the app runs, such as an approved pending tip. */
    val updates: Flow<OwnedTips>
}

/** The six tip products, the same ids as on iOS. */
object TipProducts {
    val ids: List<String> = (1..6).map { "de.kjell.zencompanion.tip.$it" }

    private val names: List<String> = listOf(
        "Small Tip",
        "Nice Tip",
        "Kind Tip",
        "Big Tip",
        "Generous Tip",
        "Huge Tip",
    )

    fun defaultName(productId: String): String {
        val index = ids.indexOf(productId)
        return if (index >= 0) names[index] else "Tip"
    }
}
