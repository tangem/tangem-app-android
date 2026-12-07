package com.tangem.features.foryou.impl.experiment

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.features.foryou.TokenOutlookVariantSupplier
import javax.inject.Inject

internal class DefaultTokenOutlookVariantSupplier @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
    private val abTestsManager: ABTestsManager,
    private val userWalletsListRepository: UserWalletsListRepository,
) : TokenOutlookVariantSupplier {

    override fun isVariantB(): Boolean {
        if (!isToggleEnabled()) return false

        val userId = userWalletsListRepository.selectedUserWallet.value?.walletId?.hashedStringValue ?: return false
        // Until the selected wallet's variants arrive, the ones on the device may be another wallet's
        if (!abTestsManager.hasFetchedVariants(userId)) return false

        return abTestsManager.getCachedValue(key = AMPLITUDE_ID) == TREATMENT_VALUE
    }

    private fun isToggleEnabled() =
        featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19865_TOKEN_OUTLOOK_AB_TEST_ENABLED)

    private companion object {
        const val AMPLITUDE_ID = "twi_1702_token_outlook_price_block"
        const val TREATMENT_VALUE = "treatment"
    }
}