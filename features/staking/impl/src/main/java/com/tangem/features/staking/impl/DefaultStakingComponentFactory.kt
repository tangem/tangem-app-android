package com.tangem.features.staking.impl

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.staking.api.StakingComponent
import com.tangem.features.staking.api.StakingFeatureEntry
import javax.inject.Inject

internal class DefaultStakingComponentFactory @Inject constructor(
    private val stakingComponentFactory: StakingComponent.Factory,
) : FeatureComponentFactory<StakingFeatureEntry> {

    override fun create(context: AppComponentContext, entry: StakingFeatureEntry): ComposableContentComponent {
        return stakingComponentFactory.create(
            context = context,
            params = StakingComponent.Params(
                userWalletId = entry.userWalletId,
                cryptoCurrency = entry.cryptoCurrency,
                integrationId = entry.integrationId,
                source = entry.source,
            ),
        )
    }
}