package com.tangem.features.onboarding.v2.addresssync

import com.tangem.domain.card.common.util.cardTypesResolver
import com.tangem.domain.models.scan.ProductType
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import javax.inject.Inject

internal class DefaultAddressSyncAvailability @Inject constructor(
    private val onboardingV2FeatureToggles: OnboardingV2FeatureToggles,
) : AddressSyncAvailability {

    override fun isAvailable(scanResponse: ScanResponse): Boolean {
        return onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled &&
            scanResponse.productType in SUPPORTED_PRODUCT_TYPES &&
            scanResponse.cardTypesResolver.isMultiwalletAllowed()
    }

    private companion object {
        val SUPPORTED_PRODUCT_TYPES = setOf(ProductType.Wallet, ProductType.Wallet2, ProductType.Ring)
    }
}