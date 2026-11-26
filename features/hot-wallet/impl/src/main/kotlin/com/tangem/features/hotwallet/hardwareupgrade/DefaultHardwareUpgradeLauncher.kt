package com.tangem.features.hotwallet.hardwareupgrade

import com.tangem.core.decompose.navigation.Router
import com.tangem.core.decompose.navigation.pushIfAbsent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.hotwallet.HardwareUpgradeLauncher
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.entry.HotWalletInnerRoute
import com.tangem.features.storiesv2.GetHardwareUpgradeStoriesVariantUseCase
import com.tangem.features.storiesv2.HardwareUpgradeStoriesVariant
import com.tangem.features.storiesv2.StoriesV2Prefetcher
import com.tangem.features.storiesv2.StoryV2Type
import javax.inject.Inject

internal class DefaultHardwareUpgradeLauncher @Inject constructor(
    private val router: Router,
    private val getHardwareUpgradeStoriesVariantUseCase: GetHardwareUpgradeStoriesVariantUseCase,
    private val storiesV2Prefetcher: StoriesV2Prefetcher,
) : HardwareUpgradeLauncher {

    override suspend fun launch(userWalletId: UserWalletId, source: HotWalletFeatureEntry.WalletHardwareBackup.Source) {
        val route = when (getHardwareUpgradeStoriesVariantUseCase()) {
            HardwareUpgradeStoriesVariant.TREATMENT -> HotWalletInnerRoute.HardwareUpgradeStories(userWalletId, source)
            HardwareUpgradeStoriesVariant.CONTROL -> HotWalletFeatureEntry.WalletHardwareBackup(userWalletId, source)
        }
        router.pushIfAbsent(route)
    }

    override fun prefetch() {
        if (getHardwareUpgradeStoriesVariantUseCase.peek() == HardwareUpgradeStoriesVariant.TREATMENT) {
            storiesV2Prefetcher.prefetch(StoryV2Type.HARDWARE_UPGRADE)
        }
    }
}