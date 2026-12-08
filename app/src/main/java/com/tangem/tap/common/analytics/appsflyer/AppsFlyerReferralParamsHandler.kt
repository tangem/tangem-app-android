package com.tangem.tap.common.analytics.appsflyer

import com.tangem.core.analytics.api.AppsFlyerConversionDataHandler
import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerDeepLinkHandler
import com.tangem.core.analytics.api.AppsFlyerDeepLinkValueHandler
import com.tangem.domain.appsflyer.AppsFlyerDeeplink
import com.tangem.domain.appsflyer.AppsFlyerDeeplinkTarget
import com.tangem.domain.appsflyer.AppsFlyerScreenLink
import com.tangem.domain.appsflyer.repository.AppsFlyerRepository
import com.tangem.domain.marketing.MarketingUidBindingRepository
import com.tangem.domain.wallets.models.AppsFlyerConversionData
import com.tangem.domain.wallets.models.ReferralParamValidator
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.extensions.uriValidate
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppsFlyerReferralParamsHandler @Inject constructor(
    private val appsFlyerRepository: AppsFlyerRepository,
    private val marketingUidBindingRepository: MarketingUidBindingRepository,
    private val coroutineScope: AppCoroutineScope,
    private val deepLinkValueHandlers: Set<@JvmSuppressWildcards AppsFlyerDeepLinkValueHandler>,
    private val pendingDeeplink: PendingAppsFlyerDeeplink,
) : AppsFlyerConversionDataHandler, AppsFlyerDeepLinkHandler {

    private val isDeferredDeepLinkHandled = AtomicBoolean(false)
    private val deliveredDeferredDeeplink = AtomicReference<String?>(null)

    // A deferred click arrives both as UDL and as conversion data, in either order
    private val boundMarketingUids = ConcurrentHashMap.newKeySet<String>()

    override fun handle(conversionData: Map<String?, Any?>) {
        if (!isFirstLaunch(conversionData)) {
            TangemLogger.i("Skipping AppsFlyer conversion data: cached install payload replayed on app open")
            return
        }

        val uid = conversionData[DEEP_LINK_SUB_3] as? String
        bindMarketingUid(uid = uid)

        if (isDeferredDeepLinkHandled.get()) {
            storeReferralParams(
                refcode = conversionData[DEEP_LINK_SUB_1] as? String,
                campaign = conversionData[DEEP_LINK_SUB_2] as? String,
            )
            TangemLogger.i("Skipping AppsFlyer conversion data deep link: it is already handled by UDL")
            return
        }

        handle(
            deepLinkValue = conversionData[DEEP_LINK_VALUE] as? String,
            afDp = conversionData[AF_DP] as? String,
            deepLinkSub1 = conversionData[DEEP_LINK_SUB_1] as? String,
            deepLinkSub2 = conversionData[DEEP_LINK_SUB_2] as? String,
            deepLinkSub3 = uid,
            isDeferredDelivery = true,
        )
    }

    override fun handle(deepLink: AppsFlyerDeepLink) {
        val isDeferredDelivery = deepLink.isDeferred == true

        val isHandled = handle(
            deepLinkValue = deepLink.deepLinkValue,
            afDp = deepLink.afDp,
            deepLinkSub1 = deepLink.deepLinkSub1,
            deepLinkSub2 = deepLink.deepLinkSub2,
            deepLinkSub3 = deepLink.deepLinkSub3,
            isDeferredDelivery = isDeferredDelivery,
        )

        if (isHandled && isDeferredDelivery) isDeferredDeepLinkHandled.set(true)
    }

    @Suppress("LongParameterList")
    private fun handle(
        deepLinkValue: String?,
        afDp: String?,
        deepLinkSub1: String?,
        deepLinkSub2: String?,
        deepLinkSub3: String?,
        isDeferredDelivery: Boolean,
    ): Boolean {
        @Suppress("NullableToStringCall")
        TangemLogger.i(
            "AppsFlyer deeplink received: value=$deepLinkValue, af_dp=$afDp, " +
                "sub1=$deepLinkSub1, sub2=$deepLinkSub2, sub3=$deepLinkSub3",
        )

        // Referral params are stored for any deep_link_value: a scenario link may also carry a referral code.
        storeReferralParams(refcode = deepLinkSub1, campaign = deepLinkSub2)
        bindMarketingUid(uid = deepLinkSub3)

        return when {
            setPendingScreenLink(deepLinkValue, isDeferredDelivery) -> true
            storeTarget(deepLinkValue, isDeferredDelivery) -> true
            storeTarget(afDp, isDeferredDelivery) -> true
            deepLinkValue != null && deepLinkValueHandlers.any { it.handle(deepLinkValue) } -> true
            else -> {
                @Suppress("NullableToStringCall")
                TangemLogger.i("Ignoring deep link with value: ${deepLinkValue ?: afDp ?: "null"}")
                false
            }
        }
    }

    private fun setPendingScreenLink(deepLinkValue: String?, isDeferredDelivery: Boolean): Boolean {
        val screenLink = AppsFlyerScreenLink.parse(ReferralParamValidator.sanitize(deepLinkValue)) ?: return false

        setPendingDeeplink(screenLink, isDeferredDelivery)
        return true
    }

    private fun storeTarget(value: String?, isDeferredDelivery: Boolean): Boolean {
        val validValue = ReferralParamValidator.sanitize(value) ?: return false

        return when (val target = AppsFlyerDeeplinkTarget.from(validValue)) {
            is AppsFlyerDeeplinkTarget.Known -> {
                if (target.deeplink == AppsFlyerDeeplink.Predictions) {
                    setPendingDeeplink(PREDICTIONS_DEEPLINK, isDeferredDelivery)
                } else {
                    storeNavigationDeeplink(target.deeplink.deepLinkValue)
                }
                true
            }
            is AppsFlyerDeeplinkTarget.TangemPayCampaign -> {
                storeNavigationDeeplink(target.key)
                true
            }
            is AppsFlyerDeeplinkTarget.Direct -> storeDirectDeeplink(target.uri, isDeferredDelivery)
            null -> false
        }
    }

    private fun storeDirectDeeplink(uri: String, isDeferredDelivery: Boolean): Boolean {
        if (!isDeferredDelivery) {
            TangemLogger.i("Ignoring direct deep link click, it is delivered as an intent: $uri")
            return false
        }

        if (!uri.uriValidate()) {
            TangemLogger.i("Ignoring deferred deep link with unsafe characters: $uri")
            return false
        }

        if (!isSupportedDeferredDeeplink(uri)) {
            TangemLogger.i("Ignoring unsupported deferred deep link: $uri")
            return false
        }

        storeNavigationDeeplink(uri)
        return true
    }

    private fun isFirstLaunch(params: Map<String?, Any?>): Boolean = params[IS_FIRST_LAUNCH]?.toString() == "true"

    private fun storeReferralParams(refcode: String?, campaign: String?) {
        val validRefcode = ReferralParamValidator.sanitize(refcode) ?: return
        val validCampaign = ReferralParamValidator.sanitize(campaign)

        @Suppress("NullableToStringCall")
        TangemLogger.i("Storing referral params: refcode=$validRefcode, campaign=$validCampaign")

        storeConversionData(refcode = validRefcode, campaign = validCampaign)
    }

    private fun bindMarketingUid(uid: String?) {
        val validUid = ReferralParamValidator.sanitize(uid) ?: return
        if (!boundMarketingUids.add(validUid)) return

        coroutineScope.launch { marketingUidBindingRepository.bind(validUid) }
    }

    private fun setPendingDeeplink(deeplink: String, isDeferredDelivery: Boolean) {
        if (isDeferredDelivery && deliveredDeferredDeeplink.getAndSet(deeplink) == deeplink) {
            TangemLogger.i("Skipping AppsFlyer deep link, the deferred click is already delivered: $deeplink")
            return
        }
        pendingDeeplink.set(deeplink)
        TangemLogger.i("AppsFlyer deep link pending: $deeplink")
    }

    private fun storeNavigationDeeplink(deepLinkValue: String) {
        coroutineScope.launch {
            appsFlyerRepository.storeNavigationDeeplink(deepLinkValue)
            TangemLogger.i("AppsFlyer navigation deep link stored: $deepLinkValue")
        }
    }

    private fun storeConversionData(refcode: String, campaign: String?) {
        coroutineScope.launch {
            appsFlyerRepository.storeIfAbsent(
                value = AppsFlyerConversionData(refcode = refcode, campaign = campaign),
            )
        }
    }

    private companion object {

        const val IS_FIRST_LAUNCH = "is_first_launch"
        const val DEEP_LINK_VALUE = "deep_link_value"
        const val DEEP_LINK_SUB_1 = "deep_link_sub1"
        const val DEEP_LINK_SUB_2 = "deep_link_sub2"
        const val DEEP_LINK_SUB_3 = "deep_link_sub3"
        const val AF_DP = "af_dp"
        const val PREDICTIONS_DEEPLINK = "tangem://predictions"
    }
}