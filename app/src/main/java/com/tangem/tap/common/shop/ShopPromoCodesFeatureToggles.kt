package com.tangem.tap.common.shop

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

interface ShopPromoCodesFeatureToggles {

    val isShopExtraPromoCodesEnabled: Boolean
}

internal class DefaultShopPromoCodesFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : ShopPromoCodesFeatureToggles {

    override val isShopExtraPromoCodesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED)
}