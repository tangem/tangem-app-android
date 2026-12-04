package com.tangem.features.callprotection.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class CallProtectionFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) {

    val isCallProtectionEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1999_CALL_PROTECTION_ENABLED)
}