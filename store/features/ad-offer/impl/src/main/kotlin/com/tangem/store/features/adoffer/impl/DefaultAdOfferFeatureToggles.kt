package com.tangem.store.features.adoffer.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.store.features.adoffer.api.AdOfferFeatureToggles

internal class DefaultAdOfferFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
) : AdOfferFeatureToggles {

    override val isAdLinkOfferEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1900_AD_LINK_OFFER_ENABLED)
}