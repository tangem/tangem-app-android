package com.tangem.features.feed.components.market.details.portfolioblock.model

import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import javax.inject.Inject

internal class GetMarketsAddFundsButtonVariantUseCase @Inject constructor(
    private val abTestsManager: ABTestsManager,
) {

    suspend operator fun invoke(): MarketsAddFundsButtonVariant {
        val value = abTestsManager.getValue(
            key = AMPLITUDE_ID,
            defaultValue = CONTROL_VALUE,
            target = ABTestTarget.AnyWallet,
        )
        return if (value == TREATMENT_VALUE) {
            MarketsAddFundsButtonVariant.TREATMENT
        } else {
            MarketsAddFundsButtonVariant.CONTROL
        }
    }

    private companion object {
        const val AMPLITUDE_ID = "twi_1975_market_chart_change_add_funds"
        const val TREATMENT_VALUE = "treatment"
        const val CONTROL_VALUE = "control"
    }
}

internal enum class MarketsAddFundsButtonVariant { CONTROL, TREATMENT }