package com.tangem.features.hotwallet.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.hotwallet.CreateCloudBackupComponent
import com.tangem.features.hotwallet.CreateWalletBackupComponent
import com.tangem.features.hotwallet.HardwareUpgradeStoriesComponent
import com.tangem.features.hotwallet.UpgradeWalletComponent
import com.tangem.features.hotwallet.WalletActivationComponent
import javax.inject.Inject

// TODO: Remove once hot wallet hosts its inner screens in its own childStack instead of the root stack
internal class HotWalletInnerComponentFactory @Inject constructor(
    private val createCloudBackupComponentFactory: CreateCloudBackupComponent.Factory,
    private val createWalletBackupComponentFactory: CreateWalletBackupComponent.Factory,
    private val hardwareUpgradeStoriesComponentFactory: HardwareUpgradeStoriesComponent.Factory,
    private val upgradeWalletComponentFactory: UpgradeWalletComponent.Factory,
    private val walletActivationComponentFactory: WalletActivationComponent.Factory,
) : FeatureComponentFactory<HotWalletInnerRoute> {

    override fun create(context: AppComponentContext, entry: HotWalletInnerRoute): ComposableContentComponent =
        when (entry) {
            is HotWalletInnerRoute.HardwareUpgradeStories -> hardwareUpgradeStoriesComponentFactory.create(
                context = context,
                params = HardwareUpgradeStoriesComponent.Params(
                    userWalletId = entry.userWalletId,
                    source = entry.source,
                ),
            )
            is HotWalletInnerRoute.UpgradeWallet -> upgradeWalletComponentFactory.create(
                context = context,
                params = UpgradeWalletComponent.Params(
                    userWalletId = entry.userWalletId,
                ),
            )
            is HotWalletInnerRoute.WalletActivation -> walletActivationComponentFactory.create(
                context = context,
                params = WalletActivationComponent.Params(
                    userWalletId = entry.userWalletId,
                    isBackupExists = entry.isBackupExists,
                ),
            )
            is HotWalletInnerRoute.CreateWalletBackup -> createWalletBackupComponentFactory.create(
                context = context,
                params = CreateWalletBackupComponent.Params(
                    userWalletId = entry.userWalletId,
                    isUpgradeFlow = entry.isUpgradeFlow,
                    analyticsSource = entry.analyticsSource,
                    analyticsAction = entry.analyticsAction,
                    nextScreen = entry.nextScreen,
                    shouldShowBackButton = entry.shouldShowBackButton,
                ),
            )
            is HotWalletInnerRoute.CreateCloudBackup -> createCloudBackupComponentFactory.create(
                context = context,
                params = CreateCloudBackupComponent.Params(
                    userWalletId = entry.userWalletId,
                ),
            )
        }
}