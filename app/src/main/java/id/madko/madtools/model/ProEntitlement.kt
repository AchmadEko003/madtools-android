package id.madko.madtools.model

enum class ProPlanId(
    val basePlanId: String,
    val fallbackPriceIdr: String
) {
    WEEKLY("weekly", "Rp 19.000"),
    MONTHLY("monthly", "Rp 59.000"),
    YEARLY("yearly", "Rp 199.000")
}

data class ProPlanOffer(
    val planId: ProPlanId,
    val formattedPrice: String,
    val offerToken: String? = null,
    val freeTrialPeriodIso: String? = null
) {
    val hasFreeTrial: Boolean
        get() = !freeTrialPeriodIso.isNullOrBlank()
}

data class ProState(
    val isPro: Boolean = false,
    val activePlanId: String? = null,
    val freeTrialsUsed: Int = 0,
    val freeTrialsMax: Int = 0,
    val isDebugOverride: Boolean = false
) {
    val freeTrialsRemaining: Int
        get() = (freeTrialsMax - freeTrialsUsed).coerceAtLeast(0)
}
