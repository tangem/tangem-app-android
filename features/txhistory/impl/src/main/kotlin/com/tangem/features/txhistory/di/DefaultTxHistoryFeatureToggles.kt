package com.tangem.features.txhistory.di

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import javax.inject.Inject

internal class DefaultTxHistoryFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : TxHistoryFeatureToggles {

    override val isSwapRateExperienceEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19144_SWAP_RATE_EXPERIENCE_ENABLED)

    override val isSwapGetHelpEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19145_SWAP_GET_HELP_ENABLED)

    override val isAccountActivationEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19401_XRPL_ACCOUNT_ACTIVATION_ENABLED)

    override val isEarnVaultHistoryEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1869_GAUNTLET_VAULT_ENABLED)

    override val isCsvExportEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19852_CSV_EXPORT_ENABLED)
}