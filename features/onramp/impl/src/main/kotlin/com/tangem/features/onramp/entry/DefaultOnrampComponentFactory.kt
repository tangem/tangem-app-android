package com.tangem.features.onramp.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.features.onramp.component.BuyCryptoComponent
import com.tangem.features.onramp.component.OnrampComponent
import com.tangem.features.onramp.component.SellCryptoComponent
import javax.inject.Inject

internal class DefaultOnrampComponentFactory @Inject constructor(
    private val onrampComponentFactory: OnrampComponent.Factory,
    private val buyCryptoComponentFactory: BuyCryptoComponent.Factory,
    private val sellCryptoComponentFactory: SellCryptoComponent.Factory,
) : FeatureComponentFactory<OnrampFeatureEntry> {

    override fun create(context: AppComponentContext, entry: OnrampFeatureEntry): ComposableContentComponent =
        when (entry) {
            is OnrampFeatureEntry.Onramp -> onrampComponentFactory.create(
                context = context,
                params = OnrampComponent.Params(
                    userWalletId = entry.userWalletId,
                    cryptoCurrency = entry.currency,
                    source = entry.source,
                    initialFiatAmount = entry.initialFiatAmount,
                ),
            )
            is OnrampFeatureEntry.Buy -> buyCryptoComponentFactory.create(
                context = context,
                params = BuyCryptoComponent.Params(userWalletId = entry.userWalletId),
            )
            is OnrampFeatureEntry.Sell -> sellCryptoComponentFactory.create(
                context = context,
                params = SellCryptoComponent.Params(userWalletId = entry.userWalletId),
            )
        }
}