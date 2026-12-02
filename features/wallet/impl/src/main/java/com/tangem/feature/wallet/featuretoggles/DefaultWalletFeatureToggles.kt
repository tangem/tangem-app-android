package com.tangem.feature.wallet.featuretoggles

import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.features.wallet.WalletFeatureToggles
import javax.inject.Inject

internal class DefaultWalletFeatureToggles @Inject constructor(
    private val featureTogglesManager: FeatureTogglesManager,
) : WalletFeatureToggles {

    override val isPermanentUpgradeBannerEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1821_PERMANENT_UPGRADE_BANNER_ENABLED)

    override val isShtorkaAutoOpenEnabled: Boolean
        get() = featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1961_SHTORKA_AUTO_OPEN_ENABLED)
}