package com.tangem.features.feed.components.market.details.portfolioblock.model

import com.tangem.core.abtests.manager.ABTestsManager
import javax.inject.Inject

internal class GetMarketsAddFundsButtonVariantUseCase @Inject constructor(
    private val abTestsManager: ABTestsManager,
) {

    operator fun invoke(): MarketsAddFundsButtonVariant {
        return if (abTestsManager.getCachedValue(key = AMPLITUDE_ID) == TREATMENT_VALUE) {
            MarketsAddFundsButtonVariant.TREATMENT
        } else {
            MarketsAddFundsButtonVariant.CONTROL
        }
    }

    private companion object {
        const val AMPLITUDE_ID = "twi_1975_markets_add_funds_button"
        const val TREATMENT_VALUE = "treatment"
    }
}

internal enum class MarketsAddFundsButtonVariant { CONTROL, TREATMENT }