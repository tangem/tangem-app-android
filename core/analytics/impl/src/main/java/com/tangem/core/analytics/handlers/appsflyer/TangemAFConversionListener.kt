package com.tangem.core.analytics.handlers.appsflyer

import com.appsflyer.AppsFlyerConversionListener
import com.tangem.core.analytics.api.AppsFlyerConversionDataHandler
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import com.tangem.domain.appsflyer.AppsFlyerDeeplink
import com.tangem.domain.wallets.models.ReferralParamValidator
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class TangemAFConversionListener @Inject constructor(
    private val googleAdsConversionDataReporter: GoogleAdsConversionDataReporter,
    private val conversionDataHandlers: Set<@JvmSuppressWildcards AppsFlyerConversionDataHandler>,
    private val linkParamsHandlers: Set<@JvmSuppressWildcards AppsFlyerLinkParamsHandler>,
    private val responseHandlers: Set<@JvmSuppressWildcards AppsFlyerResponseHandler>,
) : AppsFlyerConversionListener {

    override fun onConversionDataSuccess(p0: Map<String?, Any?>?) {
        TangemLogger.i("AppsFlyer conversion data success: ${p0.orEmpty()}")

        if (p0 != null) {
            googleAdsConversionDataReporter.handle(conversionData = p0)

            val conversionData = p0.withTangemPayCampaignDeepLink()
            conversionDataHandlers.forEach { it.handle(conversionData = conversionData) }

            // The SDK replays the cached install payload on every app open; only the first launch carries a new click
            if (conversionData[IS_FIRST_LAUNCH]?.toString() == "true") {
                val deepLink = conversionData.toDeferredDeepLink()
                linkParamsHandlers.forEach { handler ->
                    runCatching { handler.handle(deepLink = deepLink) }
                        .onFailure { TangemLogger.e("AppsFlyer link params handler failed", it) }
                }
            }
        }
        responseHandlers.forEach(AppsFlyerResponseHandler::onResponded)
    }

    override fun onConversionDataFail(p0: String?) {
        TangemLogger.e("AppsFlyer conversion data failure: ${p0.orEmpty()}")
        responseHandlers.forEach(AppsFlyerResponseHandler::onResponded)
    }

    override fun onAppOpenAttribution(p0: Map<String?, String?>?) {
        TangemLogger.i("AppsFlyer app open attribution: ${p0.orEmpty()}")
    }

    override fun onAttributionFailure(p0: String?) {
        TangemLogger.e("AppsFlyer attribution failure: ${p0.orEmpty()}")
    }

    private fun Map<String?, Any?>.withTangemPayCampaignDeepLink(): Map<String?, Any?> {
        val campaign = this[CAMPAIGN] as? String
        val isTangemPayCampaign = this[MEDIA_SOURCE] == GOOGLE_ADS_MEDIA_SOURCE &&
            campaign?.contains(TANGEM_PAY_CAMPAIGN_MARKER, ignoreCase = true) == true
        val hasDeepLink = ReferralParamValidator.sanitize(this[DEEP_LINK_VALUE] as? String) != null ||
            ReferralParamValidator.sanitize(this[AF_DP] as? String) != null

        if (!isTangemPayCampaign || hasDeepLink) return this

        val deepLinkValue = AppsFlyerDeeplink.TangemPayMobileOnboarding.deepLinkValue
        TangemLogger.i("Google Ads campaign \"$campaign\" is handled as deep_link_value=$deepLinkValue")

        return this + (DEEP_LINK_VALUE to deepLinkValue)
    }

    private fun Map<String?, Any?>.toDeferredDeepLink(): AppsFlyerDeepLink = AppsFlyerDeepLink(
        deepLinkValue = this[DEEP_LINK_VALUE] as? String,
        afDp = this[AF_DP] as? String,
        deepLinkSub1 = this[DEEP_LINK_SUB_1] as? String,
        deepLinkSub2 = this[DEEP_LINK_SUB_2] as? String,
        deepLinkSub3 = this[DEEP_LINK_SUB_3] as? String,
        deepLinkSub4 = this[DEEP_LINK_SUB_4] as? String,
        deepLinkSub5 = this[DEEP_LINK_SUB_5] as? String,
        isDeferred = true,
    )

    private companion object {
        const val IS_FIRST_LAUNCH = "is_first_launch"
        const val MEDIA_SOURCE = "media_source"
        const val CAMPAIGN = "campaign"
        const val DEEP_LINK_VALUE = "deep_link_value"
        const val AF_DP = "af_dp"
        const val DEEP_LINK_SUB_1 = "deep_link_sub1"
        const val DEEP_LINK_SUB_2 = "deep_link_sub2"
        const val DEEP_LINK_SUB_3 = "deep_link_sub3"
        const val DEEP_LINK_SUB_4 = "deep_link_sub4"
        const val DEEP_LINK_SUB_5 = "deep_link_sub5"
        const val GOOGLE_ADS_MEDIA_SOURCE = "googleadwords_int"
        const val TANGEM_PAY_CAMPAIGN_MARKER = "Tangem Pay [MO]"
    }
}