package com.tangem.features.onramp.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.onramp.OnrampEntry
import com.tangem.features.onramp.component.BuyCryptoComponent
import com.tangem.features.onramp.component.OnrampComponent
import com.tangem.features.onramp.component.SellCryptoComponent
import javax.inject.Inject

internal class DefaultOnrampComponentFactory @Inject constructor(
    private val onrampComponentFactory: OnrampComponent.Factory,
    private val buyCryptoComponentFactory: BuyCryptoComponent.Factory,
    private val sellCryptoComponentFactory: SellCryptoComponent.Factory,
) : FeatureComponentFactory<OnrampEntry> {

    override fun create(context: AppComponentContext, entry: OnrampEntry): ComposableContentComponent = when (entry) {
        is OnrampEntry.Onramp -> onrampComponentFactory.create(
            context = context,
            params = OnrampComponent.Params(
                userWalletId = entry.userWalletId,
                cryptoCurrency = entry.currency,
                source = entry.source,
                initialFiatAmount = entry.initialFiatAmount,
            ),
        )
        is OnrampEntry.Buy -> buyCryptoComponentFactory.create(
            context = context,
            params = BuyCryptoComponent.Params(userWalletId = entry.userWalletId),
        )
        is OnrampEntry.Sell -> sellCryptoComponentFactory.create(
            context = context,
            params = SellCryptoComponent.Params(userWalletId = entry.userWalletId),
        )
    }
}