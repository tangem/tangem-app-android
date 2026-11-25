package com.tangem.features.hotwallet.entry

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.hotwallet.HotWalletEntry

// TODO: Remove once hot wallet hosts its inner screens in its own childStack instead of the root stack
internal sealed interface HotWalletInnerRoute : FeatureEntry {

    data class HardwareUpgradeStories(
        val userWalletId: UserWalletId,
        val source: HotWalletEntry.WalletHardwareBackup.Source,
    ) : HotWalletInnerRoute

    data class UpgradeWallet(
        val userWalletId: UserWalletId,
    ) : HotWalletInnerRoute

    data class WalletActivation(
        val userWalletId: UserWalletId,
        val isBackupExists: Boolean,
    ) : HotWalletInnerRoute

    data class CreateWalletBackup(
        val userWalletId: UserWalletId,
        val analyticsSource: String,
        val analyticsAction: String,
        val isUpgradeFlow: Boolean = false,
        val nextScreen: FeatureEntry? = null,
        val shouldShowBackButton: Boolean = true,
    ) : HotWalletInnerRoute

    data class CreateCloudBackup(
        val userWalletId: UserWalletId,
    ) : HotWalletInnerRoute
}