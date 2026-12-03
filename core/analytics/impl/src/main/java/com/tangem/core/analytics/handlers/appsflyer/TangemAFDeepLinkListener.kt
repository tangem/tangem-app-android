package com.tangem.core.analytics.handlers.appsflyer

import com.appsflyer.deeplink.DeepLink
import com.appsflyer.deeplink.DeepLinkListener
import com.appsflyer.deeplink.DeepLinkResult
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.core.analytics.api.AppsFlyerResponseHandler
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class TangemAFDeepLinkListener @Inject constructor(
    private val deepLinkHandler: AppsFlyerDeepLinkHandler,
    private val linkParamsHandlers: Set<@JvmSuppressWildcards AppsFlyerLinkParamsHandler>,
    private val responseHandlers: Set<@JvmSuppressWildcards AppsFlyerResponseHandler>,
) : DeepLinkListener {

    override fun onDeepLinking(p0: DeepLinkResult) {
        when (p0.status) {
            DeepLinkResult.Status.FOUND -> {
                val deepLink = p0.deepLink

                @Suppress("NullableToStringCall")
                TangemLogger.i("AppsFlyer UDL payload: deferred=${deepLink.isDeferred}, click=${deepLink.clickEvent}")

                val appsFlyerDeepLink = deepLink.toAppsFlyerDeepLink()
                deepLinkHandler.handle(deepLink = appsFlyerDeepLink)
                linkParamsHandlers.forEach { handler ->
                    runCatching { handler.handle(deepLink = appsFlyerDeepLink) }
                        .onFailure { TangemLogger.e("AppsFlyer link params handler failed", it) }
                }
            }
            DeepLinkResult.Status.NOT_FOUND -> TangemLogger.i("No deep link found")
            DeepLinkResult.Status.ERROR -> TangemLogger.e("Deep link error: ${p0.error}")
        }
        responseHandlers.forEach(AppsFlyerResponseHandler::onResponded)
    }

    private fun DeepLink.toAppsFlyerDeepLink(): AppsFlyerDeepLink = AppsFlyerDeepLink(
        deepLinkValue = deepLinkValue,
        afDp = getStringValue(AF_DP),
        deepLinkSub1 = getStringValue(DEEP_LINK_SUB_1),
        deepLinkSub2 = getStringValue(DEEP_LINK_SUB_2),
        deepLinkSub3 = getStringValue(DEEP_LINK_SUB_3),
        deepLinkSub4 = getStringValue(DEEP_LINK_SUB_4),
        deepLinkSub5 = getStringValue(DEEP_LINK_SUB_5),
        isDeferred = isDeferred,
    )

    private companion object {
        const val AF_DP = "af_dp"
        const val DEEP_LINK_SUB_1 = "deep_link_sub1"
        const val DEEP_LINK_SUB_2 = "deep_link_sub2"
        const val DEEP_LINK_SUB_3 = "deep_link_sub3"
        const val DEEP_LINK_SUB_4 = "deep_link_sub4"
        const val DEEP_LINK_SUB_5 = "deep_link_sub5"
    }
}