package com.tangem.feature.swap.entry

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.swap.SwapComponent
import com.tangem.features.swap.SwapEntry
import javax.inject.Inject

internal class DefaultSwapComponentFactory @Inject constructor(
    private val swapComponentFactory: SwapComponent.Factory,
) : FeatureComponentFactory<SwapEntry> {

    override fun create(context: AppComponentContext, entry: SwapEntry): ComposableContentComponent {
        return swapComponentFactory.create(
            context = context,
            params = SwapComponent.Params(
                fromCryptoCurrency = entry.fromCryptoCurrency,
                toCryptoCurrency = entry.toCryptoCurrency,
                userWalletId = entry.userWalletId,
                screenSource = entry.screenSource,
                fromCurrencyPosition = when (entry.fromCurrencyPosition) {
                    AppRoute.Swap.CurrencyPosition.FROM -> SwapComponent.Params.CurrencyPosition.FROM
                    AppRoute.Swap.CurrencyPosition.TO -> SwapComponent.Params.CurrencyPosition.TO
                    AppRoute.Swap.CurrencyPosition.ANY -> SwapComponent.Params.CurrencyPosition.ANY
                },
                fromAmount = entry.fromAmount,
                providerId = entry.providerId,
                accountFlow = entry.accountFlow,
                intentId = entry.intentId,
            ),
        )
    }
}