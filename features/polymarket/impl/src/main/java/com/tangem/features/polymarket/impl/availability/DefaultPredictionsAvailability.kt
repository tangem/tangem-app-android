package com.tangem.features.polymarket.impl.availability

import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.features.polymarket.api.PredictionsAvailability
import javax.inject.Inject

internal class DefaultPredictionsAvailability @Inject constructor(
    private val abTestsManager: ABTestsManager,
) : PredictionsAvailability {

    override suspend fun isAvailable(): Boolean {
        val variant = abTestsManager.getValue(key = EXPERIMENT_KEY, defaultValue = OFF_VARIANT)
        return variant == ON_VARIANT
    }

    private companion object {
        const val EXPERIMENT_KEY = "twi_1576_polymarket"
        const val ON_VARIANT = "on"
        const val OFF_VARIANT = "off"
    }
}