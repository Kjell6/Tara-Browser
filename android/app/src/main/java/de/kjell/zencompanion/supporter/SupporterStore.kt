package de.kjell.zencompanion.supporter

import android.app.Activity
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SupporterLoadState {
    LOADING,
    READY,
    UNAVAILABLE,
}

sealed interface SupporterNotice {
    data object NothingToRestore : SupporterNotice
    data class Failed(val message: String) : SupporterNotice
}

data class SupporterState(
    val tips: List<TipOption> = emptyList(),
    val loadState: SupporterLoadState = SupporterLoadState.LOADING,
    /** A tip was recognized before: kept on the device. */
    val hasTipped: Boolean = false,
    /** Debug builds only: the preview's stand-in for a purchase. */
    val debugUnlocked: Boolean = false,
    val purchasingProductId: String? = null,
    /** Tips already owned on this Google account; each tier can be given once. */
    val ownedTipIds: Set<String> = emptySet(),
    val isRestoring: Boolean = false,
    val isChangingIcon: Boolean = false,
    val currentIconId: String = AppIconChoice.standard.id,
    val notice: SupporterNotice? = null,
    /**
     * A tip waits for approval (delayed payment). Kept apart from [notice], so
     * a Restore or another tip does not hide it; it ends once a tip is owned.
     */
    val isAwaitingApproval: Boolean = false,
) {
    val isSupporter: Boolean get() = hasTipped || debugUnlocked
}

/** Device storage behind [SupporterStore]; replaceable in tests. */
interface SupporterPreferences {
    var isUnlocked: Boolean
    var savedIconId: String?
}

class SharedSupporterPreferences(context: Context) : SupporterPreferences {
    private val prefs = context.applicationContext
        .getSharedPreferences("supporter", Context.MODE_PRIVATE)

    override var isUnlocked: Boolean
        get() = prefs.getBoolean(KEY_UNLOCKED, false)
        set(value) = prefs.edit().putBoolean(KEY_UNLOCKED, value).apply()

    override var savedIconId: String?
        get() = prefs.getString(KEY_ICON, null)
        set(value) = prefs.edit().putString(KEY_ICON, value).apply()

    private companion object {
        const val KEY_UNLOCKED = "supporter_unlocked"
        const val KEY_ICON = "supporter_icon"
    }
}

/**
 * One-time tips: a tip unlocks no feature, but the extra app icons are the
 * thank-you. The unlock is a one-way flag on the device; the tips themselves
 * stay owned on the Google account, so a new phone or a reinstall can find
 * them again.
 */
class SupporterStore(
    private val billing: TipBilling,
    private val iconSwitcher: AppIconSwitching,
    private val preferences: SupporterPreferences,
    private val allowDebug: Boolean = SupporterDebug.enabled,
) {
    private val _state = MutableStateFlow(
        SupporterState(
            hasTipped = preferences.isUnlocked,
            currentIconId = iconSwitcher.currentIconId()
                ?: AppIconChoice.byId(preferences.savedIconId)?.id
                ?: AppIconChoice.standard.id,
        ),
    )
    val state: StateFlow<SupporterState> = _state.asStateFlow()

    private var started = false

    /** Counts tips that arrived, so a purchase query from before one is not taken as complete. */
    private var arrivals = 0
    private val ownScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    fun isLocked(choice: AppIconChoice): Boolean = !choice.isFree && !state.value.isSupporter

    fun isCurrent(choice: AppIconChoice): Boolean = state.value.currentIconId == choice.id

    /**
     * Runs once at launch: listens for tips that complete outside the purchase
     * flow (for example a pending tip approved later), finds an earlier tip on
     * this Google account, and puts the chosen icon back if an update reset
     * the launcher aliases.
     */
    fun start() = start(ownScope)

    internal fun start(scope: CoroutineScope) {
        if (started) return
        started = true
        scope.launch {
            billing.updates.collect(::addArrived)
        }
        scope.launch {
            refreshOwnership()
            reapplySavedIcon()
        }
    }

    /**
     * Called when the app comes back to the front: catches a pending tip
     * approved in the meantime (Play asks apps to query purchases in onResume).
     */
    fun refreshOnResume(scope: CoroutineScope) {
        if (!started) return
        scope.launch { refreshOwnership() }
    }

    suspend fun loadProducts() {
        _state.update { it.copy(loadState = SupporterLoadState.LOADING) }
        try {
            val tips = billing.loadTips(TipProducts.ids)
            _state.update {
                it.copy(
                    tips = tips,
                    loadState = if (tips.isEmpty()) SupporterLoadState.UNAVAILABLE else SupporterLoadState.READY,
                )
            }
            // A launch query may have failed offline; opening the page online
            // should still find an earlier tip before the reader taps Restore.
            refreshOwnership()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update { it.copy(loadState = SupporterLoadState.UNAVAILABLE) }
        }
    }

    /** Returns whether the tip was paid. */
    suspend fun purchase(activity: Activity?, option: TipOption): Boolean {
        if (_state.value.purchasingProductId != null) return false
        _state.update { it.copy(purchasingProductId = option.id, notice = null) }
        try {
            val outcome = try {
                billing.purchase(activity, option.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                PurchaseOutcome.Failed(
                    e.message?.takeIf { it.isNotBlank() }
                        ?: "The purchase couldn't be completed. Please try again.",
                )
            }
            when (outcome) {
                PurchaseOutcome.Purchased -> addArrived(OwnedTips(productIds = setOf(option.id)))
                PurchaseOutcome.Pending -> addArrived(OwnedTips(pendingIds = setOf(option.id)))
                PurchaseOutcome.Cancelled -> Unit
                is PurchaseOutcome.Failed -> _state.update {
                    it.copy(notice = SupporterNotice.Failed(outcome.message))
                }
            }
            return outcome == PurchaseOutcome.Purchased
        } finally {
            _state.update { it.copy(purchasingProductId = null) }
        }
    }

    /** Only ever from the Restore button: checks this Google account's tips. */
    suspend fun restore() {
        if (_state.value.isRestoring || _state.value.isSupporter) return
        _state.update { it.copy(isRestoring = true, notice = null) }
        try {
            val owned = try {
                queryOwned()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        notice = SupporterNotice.Failed(
                            e.message?.takeIf { it.isNotBlank() }
                                ?: "Couldn't check for an earlier tip. Please try again.",
                        ),
                    )
                }
                return
            }
            if (!_state.value.isSupporter && !owned.hasPending) {
                _state.update { it.copy(notice = SupporterNotice.NothingToRestore) }
            }
        } finally {
            _state.update { it.copy(isRestoring = false) }
        }
    }

    /**
     * Sets the app icon. Returns whether [choice] is the icon in use
     * afterwards: false when it is still locked or Android refused the change.
     */
    suspend fun choose(choice: AppIconChoice): Boolean {
        if (isLocked(choice)) return false
        if (isCurrent(choice)) return true
        if (_state.value.isChangingIcon) return false
        _state.update { it.copy(isChangingIcon = true, notice = null) }
        return try {
            iconSwitcher.setIcon(choice)
            val current = iconSwitcher.currentIconId() ?: choice.id
            if (current == choice.id) preferences.savedIconId = choice.id
            _state.update { it.copy(currentIconId = current) }
            current == choice.id
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.update {
                it.copy(
                    currentIconId = iconSwitcher.currentIconId() ?: it.currentIconId,
                    notice = SupporterNotice.Failed("The app icon couldn't be changed."),
                )
            }
            false
        } finally {
            _state.update { it.copy(isChangingIcon = false) }
        }
    }

    /** Debug builds only: the preview's stand-in for a purchase. */
    fun debugTip() {
        if (!allowDebug) return
        _state.update { it.copy(debugUnlocked = true) }
    }

    /** Debug builds only: back to before any tip, to see the locked icons again. */
    fun debugResetTip() {
        if (!allowDebug) return
        preferences.isUnlocked = false
        _state.update {
            it.copy(
                hasTipped = false,
                debugUnlocked = false,
                isAwaitingApproval = false,
                notice = null,
            )
        }
    }

    suspend fun refreshOwnership() {
        try {
            queryOwned()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline or no Play Store: the next resume asks again.
        }
    }

    /**
     * Asks for everything owned. The answer replaces what was known, so a
     * refunded tier can be given again; the icons stay unlocked either way.
     */
    private suspend fun queryOwned(): OwnedTips {
        val arrivalsBefore = arrivals
        val owned = billing.ownedTips()
        if (arrivals != arrivalsBefore) {
            addArrived(owned)
            return owned
        }
        _state.update {
            it.copy(ownedTipIds = owned.productIds, isAwaitingApproval = owned.hasPending)
        }
        if (owned.productIds.isNotEmpty()) recognizeTip()
        return owned
    }

    private fun addArrived(owned: OwnedTips) {
        arrivals += 1
        _state.update {
            it.copy(
                ownedTipIds = it.ownedTipIds + owned.productIds,
                isAwaitingApproval = it.isAwaitingApproval || owned.hasPending,
            )
        }
        if (owned.productIds.isNotEmpty()) recognizeTip()
    }

    private fun recognizeTip() {
        preferences.isUnlocked = true
        _state.update {
            it.copy(
                hasTipped = true,
                isAwaitingApproval = false,
                notice = if (it.notice == SupporterNotice.NothingToRestore) null else it.notice,
            )
        }
    }

    private suspend fun reapplySavedIcon() {
        val saved = AppIconChoice.byId(preferences.savedIconId) ?: return
        if (_state.value.currentIconId == saved.id || isLocked(saved)) return
        try {
            iconSwitcher.setIcon(saved)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val current = iconSwitcher.currentIconId() ?: saved.id
        _state.update { it.copy(currentIconId = current) }
    }

    companion object {
        @Volatile
        private var sharedInstance: SupporterStore? = null

        fun shared(context: Context): SupporterStore =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: SupporterStore(
                    billing = PlayTipBilling(context.applicationContext),
                    iconSwitcher = LiveAppIconSwitcher(context.applicationContext),
                    preferences = SharedSupporterPreferences(context.applicationContext),
                ).also { sharedInstance = it }
            }
    }
}
