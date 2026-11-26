package com.tangem.feature.swap.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.swap.SwapComponent
import com.tangem.features.swap.SwapFeatureEntry
import javax.inject.Inject

internal class DefaultSwapComponentFactory @Inject constructor(
    private val swapComponentFactory: SwapComponent.Factory,
) : FeatureComponentFactory<SwapFeatureEntry> {

    override fun create(context: AppComponentContext, entry: SwapFeatureEntry): ComposableContentComponent {
        return swapComponentFactory.create(
            context = context,
            params = SwapComponent.Params(
                fromCryptoCurrency = entry.fromCryptoCurrency,
                toCryptoCurrency = entry.toCryptoCurrency,
                userWalletId = entry.userWalletId,
                screenSource = entry.screenSource,
                fromCurrencyPosition = when (entry.fromCurrencyPosition) {
                    SwapFeatureEntry.CurrencyPosition.FROM -> SwapComponent.Params.CurrencyPosition.FROM
                    SwapFeatureEntry.CurrencyPosition.TO -> SwapComponent.Params.CurrencyPosition.TO
                    SwapFeatureEntry.CurrencyPosition.ANY -> SwapComponent.Params.CurrencyPosition.ANY
                },
                fromAmount = entry.fromAmount,
                providerId = entry.providerId,
                accountFlow = entry.accountFlow,
                intentId = entry.intentId,
            ),
        )
    }
}