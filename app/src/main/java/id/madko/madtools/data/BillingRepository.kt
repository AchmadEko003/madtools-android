package id.madko.madtools.data

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
import id.madko.madtools.model.ProPlanId
import id.madko.madtools.model.ProPlanOffer
import id.madko.madtools.model.ProState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val Context.proDataStore: DataStore<Preferences> by preferencesDataStore(name = "madtools_pro_prefs")

sealed interface PurchaseLaunchResult {
    data object Launched : PurchaseLaunchResult
    data object ProductNotConfigured : PurchaseLaunchResult
    data class Error(val message: String) : PurchaseLaunchResult
}

class BillingRepository(private val context: Context) {

    private object Keys {
        val IS_PRO_CACHED = booleanPreferencesKey("is_pro_cached")
        val ACTIVE_PLAN_ID = stringPreferencesKey("active_plan_id")
        val LAST_VERIFIED_AT = longPreferencesKey("last_verified_at")
        val FREE_TRIALS_USED = intPreferencesKey("free_trials_used")
        val DEBUG_PRO_OVERRIDE = booleanPreferencesKey("debug_pro_override")
    }

    val isDebuggable: Boolean = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _offers = MutableStateFlow(defaultFallbackOffers())
    val offers: StateFlow<List<ProPlanOffer>> = _offers.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var cachedProductDetails: ProductDetails? = null

    val proState: StateFlow<ProState> = context.proDataStore.data
        .map { prefs ->
            val cachedPro = prefs[Keys.IS_PRO_CACHED] ?: false
            val lastVerified = prefs[Keys.LAST_VERIFIED_AT] ?: 0L
            val withinGrace = cachedPro && (System.currentTimeMillis() - lastVerified) <= OFFLINE_GRACE_MS
            val debugOverride = isDebuggable && (prefs[Keys.DEBUG_PRO_OVERRIDE] ?: false)
            ProState(
                isPro = debugOverride || withinGrace,
                activePlanId = if (debugOverride) "debug" else prefs[Keys.ACTIVE_PLAN_ID],
                freeTrialsUsed = prefs[Keys.FREE_TRIALS_USED] ?: 0,
                freeTrialsMax = MAX_FREE_TRIALS,
                isDebugOverride = debugOverride
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, ProState())

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
            scope.launch { handlePurchases(purchases) }
        } else if (billingResult.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
            _statusMessage.value = billingResult.debugMessage.ifBlank { null }
        }
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(context)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    init {
        connectAndRefresh()
    }

    fun connectAndRefresh() {
        if (billingClient.isReady) {
            queryProductsAndPurchases()
            return
        }
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProductsAndPurchases()
                }
            }

            override fun onBillingServiceDisconnected() {
                // Will reconnect on next explicit refresh or purchase attempt
            }
        })
    }

    fun restorePurchases(onResult: (Boolean) -> Unit = {}) {
        if (!billingClient.isReady) {
            connectAndRefresh()
            onResult(proState.value.isPro)
            return
        }
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { result, purchases ->
            scope.launch {
                val restored = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                    handlePurchases(purchases)
                } else {
                    proState.value.isPro
                }
                onResult(restored)
            }
        }
    }

    fun launchPurchase(activity: Activity, planId: ProPlanId): PurchaseLaunchResult {
        val pd = cachedProductDetails
        val offer = _offers.value.firstOrNull { it.planId == planId }
        val offerToken = offer?.offerToken
        if (pd == null || offerToken.isNullOrBlank()) {
            connectAndRefresh()
            return PurchaseLaunchResult.ProductNotConfigured
        }
        val pdParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(pd)
            .setOfferToken(offerToken)
            .build()
        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(pdParams))
            .build()
        val result = billingClient.launchBillingFlow(activity, flowParams)
        return if (result.responseCode == BillingClient.BillingResponseCode.OK) {
            PurchaseLaunchResult.Launched
        } else {
            PurchaseLaunchResult.Error(result.debugMessage.ifBlank { "Billing error ${result.responseCode}" })
        }
    }

    suspend fun tryAcquireProAccess(requiresPro: Boolean): Boolean {
        if (!requiresPro) return true
        val current = proState.value
        if (current.isPro) return true

        var granted = false
        context.proDataStore.edit { prefs ->
            val used = prefs[Keys.FREE_TRIALS_USED] ?: 0
            if (used < MAX_FREE_TRIALS) {
                prefs[Keys.FREE_TRIALS_USED] = used + 1
                granted = true
            }
        }
        return granted
    }

    suspend fun setDebugProOverride(enabled: Boolean) {
        if (!isDebuggable) return
        context.proDataStore.edit { prefs ->
            prefs[Keys.DEBUG_PRO_OVERRIDE] = enabled
        }
    }

    suspend fun resetFreeTrialsForDebug() {
        if (!isDebuggable) return
        context.proDataStore.edit { prefs ->
            prefs[Keys.FREE_TRIALS_USED] = 0
        }
    }

    private fun queryProductsAndPurchases() {
        val product = QueryProductDetailsParams.Product.newBuilder()
            .setProductId(SUB_PRODUCT_ID)
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(listOf(product))
            .build()

        billingClient.queryProductDetailsAsync(params) { result, detailsList ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK && detailsList.isNotEmpty()) {
                val pd = detailsList.first()
                cachedProductDetails = pd
                val mapped = ProPlanId.entries.map { plan ->
                    val matchingOffers = pd.subscriptionOfferDetails
                        ?.filter { it.basePlanId == plan.basePlanId }
                        .orEmpty()
                    // Prefer an eligible free-trial offer if Google Play returns one for this account;
                    // once used/canceled, Play omits it and we naturally fall back to the paid base offer.
                    val trialOffer = matchingOffers.firstOrNull { offer ->
                        offer.pricingPhases.pricingPhaseList.any { it.priceAmountMicros == 0L }
                    }
                    val selectedOffer = trialOffer ?: matchingOffers.firstOrNull()
                    val phases = selectedOffer?.pricingPhases?.pricingPhaseList.orEmpty()
                    val freePhase = phases.firstOrNull { it.priceAmountMicros == 0L }
                    val recurringPhase = phases.lastOrNull { it.priceAmountMicros > 0L }
                    ProPlanOffer(
                        planId = plan,
                        formattedPrice = recurringPhase?.formattedPrice ?: plan.fallbackPriceIdr,
                        offerToken = selectedOffer?.offerToken,
                        freeTrialPeriodIso = freePhase?.billingPeriod
                    )
                }
                _offers.value = mapped
            }
        }

        val purchaseParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(purchaseParams) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                scope.launch { handlePurchases(purchases) }
            }
        }
    }

    private suspend fun handlePurchases(purchases: List<Purchase>): Boolean {
        val activePurchase = purchases.firstOrNull { purchase ->
            purchase.products.contains(SUB_PRODUCT_ID) &&
                purchase.purchaseState == Purchase.PurchaseState.PURCHASED
        }
        if (activePurchase != null) {
            if (!activePurchase.isAcknowledged) {
                val ackParams = AcknowledgePurchaseParams.newBuilder()
                    .setPurchaseToken(activePurchase.purchaseToken)
                    .build()
                billingClient.acknowledgePurchase(ackParams) { /* handled asynchronously */ }
            }
            context.proDataStore.edit { prefs ->
                prefs[Keys.IS_PRO_CACHED] = true
                prefs[Keys.LAST_VERIFIED_AT] = System.currentTimeMillis()
                prefs[Keys.ACTIVE_PLAN_ID] = activePurchase.products.firstOrNull() ?: SUB_PRODUCT_ID
            }
            return true
        } else {
            val prev = context.proDataStore.data.first()
            if (prev[Keys.IS_PRO_CACHED] == true) {
                context.proDataStore.edit { prefs ->
                    prefs[Keys.IS_PRO_CACHED] = false
                    prefs.remove(Keys.ACTIVE_PLAN_ID)
                }
            }
            return false
        }
    }

    private fun defaultFallbackOffers(): List<ProPlanOffer> = ProPlanId.entries.map { plan ->
        ProPlanOffer(planId = plan, formattedPrice = plan.fallbackPriceIdr, offerToken = null)
    }

    companion object {
        const val SUB_PRODUCT_ID = "madtools_pro"
        const val MAX_FREE_TRIALS = 0
        private const val OFFLINE_GRACE_MS = 3L * 24L * 60L * 60L * 1000L
    }
}
