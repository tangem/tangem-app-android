package com.tangem.store.features.shop.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.store.features.shop.api.ShopPromoCodesFeatureToggles

internal class DefaultShopPromoCodesFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : ShopPromoCodesFeatureToggles {

    override val isShopExtraPromoCodesEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED)
}