package com.tangem.features.polymarket.impl.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import javax.inject.Inject

internal class DefaultPolymarketComponentFactory @Inject constructor(
    private val polymarketComponentFactory: PolymarketComponent.Factory,
) : FeatureComponentFactory<PolymarketFeatureEntry> {

    override fun create(context: AppComponentContext, entry: PolymarketFeatureEntry): ComposableContentComponent {
        return polymarketComponentFactory.create(
            context = context,
            params = PolymarketComponent.Params(
                userWalletId = entry.userWalletId,
                isFromDeeplink = entry.isFromDeeplink,
                welcomeFirstSource = entry.welcomeFirstSource,
            ),
        )
    }
}