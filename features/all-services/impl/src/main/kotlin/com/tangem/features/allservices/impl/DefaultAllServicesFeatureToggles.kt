package com.tangem.features.allservices.impl

import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.allservices.api.AllServicesFeatureToggles
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async

/**
 * TWI-1720: the test is split by device, and All Services is shown for every wallet on the device as soon as any of
 * them is in treatment, hence [ABTestTarget.AnyWallet]. The toggle stays a kill switch in front of the test.
 */
internal class DefaultAllServicesFeatureToggles(
    private val featureTogglesManager: FeatureTogglesManager,
    private val abTestsManager: ABTestsManager,
    appScope: AppCoroutineScope,
) : AllServicesFeatureToggles {

    @Volatile
    private var isTreatment = false

    // In the app scope: the variant (and its exposure) is read once even if the first caller is cancelled
    private val variantFetch = appScope.async(start = CoroutineStart.LAZY) {
        val variant = abTestsManager.getValue(
            key = EXPERIMENT_KEY,
            defaultValue = CONTROL_VALUE,
            target = ABTestTarget.AnyWallet,
        )
        isTreatment = variant == TREATMENT_VALUE
    }

    private val isToggleEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1720_ALL_SERVICES_ENABLED)

    override val isAllServicesEnabled: Boolean
        get() = isToggleEnabled && isTreatment

    override val isPhaseTwoEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_2020_ALL_SERVICES_PHASE_TWO_ENABLED)

    override suspend fun fetchAllServicesVariant() {
        if (isToggleEnabled) variantFetch.await()
    }

    private companion object {
        const val EXPERIMENT_KEY = "twi_1720_all_services"
        const val CONTROL_VALUE = "control"
        const val TREATMENT_VALUE = "treatment"
    }
}