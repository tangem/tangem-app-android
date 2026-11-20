package com.tangem.features.txhistory.di

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import javax.inject.Inject

internal class DefaultTxHistoryFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : TxHistoryFeatureToggles {

    override val isLendingHistoryEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1676_EARN_ENABLED)

    override val isSwapImprovementsPhase5Enabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1793_SWAP_IMPROVEMENTS_PHASE_5_ENABLED)
}