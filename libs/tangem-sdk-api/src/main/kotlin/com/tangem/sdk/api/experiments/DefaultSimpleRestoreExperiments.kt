package com.tangem.sdk.api.experiments

import com.tangem.core.abtests.manager.ABTestTarget
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class DefaultSimpleRestoreExperiments @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
    private val abTestsManager: ABTestsManager,
) : SimpleRestoreExperiments {

    override val isAccessCodeScreensEnabled: Boolean
        get() = isTreatment(ACCESS_CODE_SCREENS_KEY)

    override val isForgotAccessCodeEnabled: Boolean
        get() = isTreatment(FORGOT_ACCESS_CODE_KEY)

    override val isActivatedWalletSyncEnabled: Boolean
        get() = isTreatment(ACTIVATED_WALLET_ONBOARDING_KEY)

    private fun isTreatment(key: String): Boolean {
        if (!featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1814_NEW_USER_CODE_FLOWS_ENABLED)) return false

        val variant = abTestsManager.getCachedValue(key = key, defaultValue = CONTROL, target = ABTestTarget.Device)
        return variant == TREATMENT
    }

    private companion object {
        const val ACCESS_CODE_SCREENS_KEY = "twi_1814_access_code_screens"
        const val FORGOT_ACCESS_CODE_KEY = "twi_1815_forgot_access_code"
        const val ACTIVATED_WALLET_ONBOARDING_KEY = "twi_1348_activated_wallet_onboarding"
        const val CONTROL = "control"
        const val TREATMENT = "treatment"
    }
}