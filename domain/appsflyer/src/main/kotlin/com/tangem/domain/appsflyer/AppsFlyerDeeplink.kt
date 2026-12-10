package com.tangem.domain.appsflyer

/** Known AppsFlyer navigational deep links, keyed by their `deep_link_value`. */
enum class AppsFlyerDeeplink(val deepLinkValue: String) {
    TangemPayMobileOnboarding(deepLinkValue = "tpay_mobileonboard"),
    Referral(deepLinkValue = "referral"),
    Predictions(deepLinkValue = "predictions"),
    JointShortFlow(deepLinkValue = "joint_short_flow"),
    ;

    companion object {
        fun from(deepLinkValue: String?): AppsFlyerDeeplink? = entries.firstOrNull { it.deepLinkValue == deepLinkValue }
    }
}