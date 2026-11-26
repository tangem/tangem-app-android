package com.tangem.features.yield.supply.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.features.yield.supply.api.YieldSupplyEntryComponent
import javax.inject.Inject

internal class DefaultYieldSupplyComponentFactory @Inject constructor(
    private val yieldSupplyEntryComponentFactory: YieldSupplyEntryComponent.Factory,
) : FeatureComponentFactory<YieldSupplyFeatureEntry> {

    override fun create(context: AppComponentContext, entry: YieldSupplyFeatureEntry): ComposableContentComponent {
        return yieldSupplyEntryComponentFactory.create(
            context = context,
            params = YieldSupplyEntryComponent.Params(
                userWalletId = entry.userWalletId,
                cryptoCurrency = entry.cryptoCurrency,
                apy = entry.apy,
                account = entry.account,
                source = entry.source,
            ),
        )
    }
}