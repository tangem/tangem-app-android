package com.tangem.features.yield.supply.impl.main.experiment

import com.tangem.core.abtests.manager.ABTestsManager
import javax.inject.Inject

internal class GetYieldModeButtonVariantUseCase @Inject constructor(
    private val abTestsManager: ABTestsManager,
) {

    operator fun invoke(): YieldModeButtonVariant {
        return if (abTestsManager.getCachedValue(key = AMPLITUDE_ID) == TREATMENT_VALUE) {
            YieldModeButtonVariant.TREATMENT
        } else {
            YieldModeButtonVariant.CONTROL
        }
    }

    private companion object {
        const val AMPLITUDE_ID = "twi_2021_yield_mode_enable_button"
        const val TREATMENT_VALUE = "treatment"
    }
}

internal enum class YieldModeButtonVariant { CONTROL, TREATMENT }