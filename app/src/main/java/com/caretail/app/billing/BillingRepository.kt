package com.caretail.app.billing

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
import com.caretail.app.analytics.AnalyticsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BillingRepository(
    context: Context,
    private val entitlementStore: PremiumEntitlementStore,
    private val analyticsTracker: AnalyticsTracker,
) : PurchasesUpdatedListener {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(BillingUiState())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var isConnecting = false
    private var activePurchasePlan: PremiumPlan? = null

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .build(),
        )
        // Billing Library 8+: the client reconnects by itself when a call is made on a
        // disconnected service, so we no longer retry from onBillingServiceDisconnected.
        .enableAutoServiceReconnection()
        .build()

    fun startConnection() {
        if (billingClient.isReady || isConnecting) return
        isConnecting = true
        _uiState.value = _uiState.value.copy(status = BillingStatus.Loading, isLoading = true, errorMessage = null)
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                isConnecting = false
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    queryProducts()
                    queryActivePurchases(showFeedback = false)
                } else {
                    setUnavailable()
                }
            }

            override fun onBillingServiceDisconnected() {
                isConnecting = false
                _uiState.value = _uiState.value.copy(
                    status = BillingStatus.ProductsUnavailable,
                    isLoading = false,
                    errorMessage = ProductsUnavailableMessage,
                )
            }
        })
    }

    fun launchPurchase(activity: Activity, plan: PremiumPlan) {
        val product = _uiState.value.products.firstOrNull { it.plan == plan }
        if (product == null) {
            analyticsTracker.trackPurchaseFailed(
                plan = plan.analyticsValue,
                source = AnalyticsTracker.SourceBilling,
                result = AnalyticsTracker.Results.Unavailable,
                errorType = "product_unavailable",
            )
            emitMessage(ProductsUnavailableMessage)
            startConnection()
            return
        }

        val productDetailsParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(product.productDetails)
        product.offerToken?.let(productDetailsParamsBuilder::setOfferToken)

        val flowParams = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productDetailsParamsBuilder.build()))
            .build()
        _uiState.value = _uiState.value.copy(status = BillingStatus.PurchaseInProgress, errorMessage = null)
        activePurchasePlan = plan
        val result = billingClient.launchBillingFlow(activity, flowParams)
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            _uiState.value = _uiState.value.copy(status = BillingStatus.PurchaseError, isLoading = false)
            analyticsTracker.trackPurchaseFailed(
                plan = plan.analyticsValue,
                source = AnalyticsTracker.SourceBilling,
                result = AnalyticsTracker.Results.Failed,
                errorType = billingErrorType(result.responseCode),
            )
            activePurchasePlan = null
            emitMessage(friendlyBillingMessage(result.responseCode))
        }
    }

    fun restorePurchases() {
        if (!billingClient.isReady) {
            startConnection()
            emitMessage("Connecting to Google Play. Please try restore again in a moment.")
            return
        }
        queryActivePurchases(showFeedback = true)
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> handlePurchases(
                purchases.orEmpty(),
                showRestoreFeedback = false,
                trackPurchaseFlowResult = true,
            )
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                _uiState.value = _uiState.value.copy(status = BillingStatus.ProductsLoaded, isLoading = false)
                analyticsTracker.trackPurchaseFailed(
                    plan = activePurchasePlan?.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                    result = AnalyticsTracker.Results.Canceled,
                    errorType = "user_canceled",
                )
                activePurchasePlan = null
                emitMessage("Purchase canceled.")
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                analyticsTracker.trackPurchaseFailed(
                    plan = activePurchasePlan?.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                    result = AnalyticsTracker.Results.Failed,
                    errorType = billingErrorType(billingResult.responseCode),
                )
                activePurchasePlan = null
                queryActivePurchases(showFeedback = true)
            }
            BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> {
                _uiState.value = _uiState.value.copy(status = BillingStatus.PurchaseError, isLoading = false)
                analyticsTracker.trackPurchaseFailed(
                    plan = activePurchasePlan?.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                    result = AnalyticsTracker.Results.Failed,
                    errorType = billingErrorType(billingResult.responseCode),
                )
                activePurchasePlan = null
                emitMessage("Google Play Billing disconnected. Please try again.")
                startConnection()
            }
            else -> {
                _uiState.value = _uiState.value.copy(status = BillingStatus.PurchaseError, isLoading = false)
                analyticsTracker.trackPurchaseFailed(
                    plan = activePurchasePlan?.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                    result = AnalyticsTracker.Results.Failed,
                    errorType = billingErrorType(billingResult.responseCode),
                )
                activePurchasePlan = null
                emitMessage(friendlyBillingMessage(billingResult.responseCode))
            }
        }
    }

    private fun queryProducts() {
        val products = PremiumPlan.entries.map { plan ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(plan.productId)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()

        billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val mappedProducts = productDetailsResult.productDetailsList.mapNotNull(::mapProductDetails)
                _uiState.value = _uiState.value.copy(
                    status = if (mappedProducts.isEmpty()) BillingStatus.ProductsUnavailable else BillingStatus.ProductsLoaded,
                    isLoading = false,
                    products = mappedProducts,
                    errorMessage = if (mappedProducts.isEmpty()) {
                        ProductsUnavailableMessage
                    } else {
                        null
                    },
                    isPremium = PremiumManager.isPremium.value,
                )
            } else {
                setUnavailable()
            }
        }
    }

    private fun queryActivePurchases(showFeedback: Boolean) {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                handlePurchases(
                    purchases,
                    showRestoreFeedback = showFeedback,
                    trackPurchaseFlowResult = false,
                )
            } else if (showFeedback) {
                emitMessage(friendlyBillingMessage(billingResult.responseCode))
            }
        }
    }

    private fun handlePurchases(
        purchases: List<Purchase>,
        showRestoreFeedback: Boolean,
        trackPurchaseFlowResult: Boolean,
    ) {
        val activePurchases = purchases.filter { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                purchase.products.any { productId -> PremiumPlan.entries.any { it.productId == productId } }
        }
        val pendingPurchases = purchases.filter { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PENDING &&
                purchase.products.any { productId -> PremiumPlan.entries.any { it.productId == productId } }
        }

        activePurchases.forEach(::acknowledgeIfNeeded)

        val hasPremium = activePurchases.isNotEmpty()
        PremiumManager.setBillingEntitlement(hasPremium)
        scope.launch {
            entitlementStore.saveEntitlement(hasActiveSubscription = hasPremium)
        }
        _uiState.value = _uiState.value.copy(
            status = when {
                hasPremium && showRestoreFeedback -> BillingStatus.Restored
                hasPremium -> BillingStatus.PurchaseSuccess
                pendingPurchases.isNotEmpty() -> BillingStatus.PurchasePending
                else -> BillingStatus.NotPremium
            },
            isLoading = false,
            isPremium = PremiumManager.isPremium.value,
        )

        if (showRestoreFeedback) {
            emitMessage(if (hasPremium) "Premium restored." else "No active Premium subscription found.")
        } else if (pendingPurchases.isNotEmpty()) {
            emitMessage("Your purchase is pending. Premium will unlock when payment is confirmed.")
        } else if (hasPremium) {
            emitMessage("Premium unlocked. Thank you for supporting CareTail.")
        }

        if (trackPurchaseFlowResult) {
            val purchasedPlan = activePurchases.firstOrNull()?.premiumPlan()
            when {
                hasPremium && purchasedPlan != null -> analyticsTracker.trackPurchaseCompleted(
                    plan = purchasedPlan.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                )
                pendingPurchases.isEmpty() -> analyticsTracker.trackPurchaseFailed(
                    plan = activePurchasePlan?.analyticsValue,
                    source = AnalyticsTracker.SourceBilling,
                    result = AnalyticsTracker.Results.EmptyPurchase,
                    errorType = "no_premium_purchase",
                )
            }
            activePurchasePlan = null
        }
    }

    private fun acknowledgeIfNeeded(purchase: Purchase) {
        if (purchase.isAcknowledged) return
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(params) { result ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                emitMessage("Purchase received, but acknowledgement is still pending.")
            }
        }
    }

    private fun mapProductDetails(productDetails: ProductDetails): PremiumProduct? {
        val plan = PremiumPlan.entries.firstOrNull { it.productId == productDetails.productId } ?: return null
        val offer = productDetails.subscriptionOfferDetails
            ?.filter { it.basePlanId == plan.basePlanId }
            ?.sortedWith(compareBy<ProductDetails.SubscriptionOfferDetails> { it.offerId != null })
            ?.firstOrNull() ?: return null
        val pricingPhase = offer?.pricingPhases?.pricingPhaseList?.lastOrNull()
        return PremiumProduct(
            plan = plan,
            productId = productDetails.productId,
            basePlanId = offer?.basePlanId ?: plan.basePlanId,
            title = productDetails.title,
            description = productDetails.description,
            price = pricingPhase?.formattedPrice ?: plan.fallbackPrice,
            productDetails = productDetails,
            offerToken = offer?.offerToken,
        )
    }

    private fun setUnavailable() {
        _uiState.value = _uiState.value.copy(
            status = BillingStatus.ProductsUnavailable,
            isLoading = false,
            errorMessage = ProductsUnavailableMessage,
        )
    }

    private fun emitMessage(message: String) {
        scope.launch { _messages.emit(message) }
    }

    private fun friendlyBillingMessage(responseCode: Int): String = when (responseCode) {
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> "Google Play Billing is unavailable. Please try again later."
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> "Google Play Billing is not available on this device."
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> "This Premium plan is unavailable right now."
        BillingClient.BillingResponseCode.ERROR -> "Google Play Billing could not complete that request."
        else -> "Purchase could not be completed. Please try again."
    }

    private fun billingErrorType(responseCode: Int): String = when (responseCode) {
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> "service_unavailable"
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> "billing_unavailable"
        BillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> "item_unavailable"
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> "item_already_owned"
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> "service_disconnected"
        BillingClient.BillingResponseCode.DEVELOPER_ERROR -> "developer_error"
        BillingClient.BillingResponseCode.ERROR -> "billing_error"
        else -> "billing_response_$responseCode"
    }

    private fun Purchase.premiumPlan(): PremiumPlan? =
        products.firstNotNullOfOrNull { productId ->
            PremiumPlan.entries.firstOrNull { plan -> plan.productId == productId }
        }

    private companion object {
        const val ProductsUnavailableMessage = "Premium is temporarily unavailable. Please try again later."
    }
}

val PremiumPlan.analyticsValue: String
    get() = name.lowercase()
