package com.tangem.store.features.shop.impl

import com.tangem.core.analytics.api.AppsFlyerDeepLink
import com.tangem.core.analytics.api.AppsFlyerLinkParamsHandler
import com.tangem.domain.wallets.models.ReferralParamValidator
import com.tangem.domain.wallets.models.ShopExtraPromoCodes
import com.tangem.domain.wallets.repository.ShopPromoCodesRepository
import com.tangem.store.features.shop.api.ShopPromoCodesFeatureToggles
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class ShopPromoCodesLinkParamsHandler @Inject constructor(
    private val shopPromoCodesRepository: ShopPromoCodesRepository,
    private val shopPromoCodesFeatureToggles: ShopPromoCodesFeatureToggles,
    private val appCoroutineScope: AppCoroutineScope,
) : AppsFlyerLinkParamsHandler {

    override fun handle(deepLink: AppsFlyerDeepLink) {
        if (!shopPromoCodesFeatureToggles.isShopExtraPromoCodesEnabled) return

        val codes = ShopExtraPromoCodes(
            extra = ReferralParamValidator.sanitize(deepLink.deepLinkSub4),
            delivery = ReferralParamValidator.sanitize(deepLink.deepLinkSub5),
        )
        if (codes.isEmpty) return

        @Suppress("NullableToStringCall")
        TangemLogger.i("Storing shop promo codes, deferred=${deepLink.isDeferred}: $codes", shouldSanitize = false)
        appCoroutineScope.launch { shopPromoCodesRepository.saveExtraPromoCodes(codes) }
    }
}