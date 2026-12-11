package com.tangem.features.swap.v2.impl

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import javax.inject.Inject

internal class SendWithSwapFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) {

    val isSwapLiquidityImpactEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_19148_SWAP_LIQUIDITY_IMPACT_ENABLED,
        )

    val isFeeForSentAmountEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(
            toggle = FeatureToggles.AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED,
        )
}