package com.tangem.features.polymarket.impl.onboarding.walletchoice

import androidx.compose.runtime.Composable
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketWalletChoiceModel

/**
 * "Choose wallet" sheet over the wallet-less Welcome.
 *

 * [getOrCreateModel].
 */
internal class PolymarketWalletChoiceComponent(
    appComponentContext: AppComponentContext,
    params: PolymarketWalletChoiceModel.Params,
    portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : ComposableBottomSheetComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketWalletChoiceModel = getOrCreateModel(params = params)

    private val selectorComponent = portfolioSelectorComponentFactory.create(
        context = child(key = "polymarketWalletChoiceSelector"),
        params = PortfolioSelectorComponent.Params(
            portfolioFetcher = model.portfolioFetcher,
            controller = model.portfolioSelectorController,
            bsCallback = model.bottomSheetCallback,
            settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true),
        ),
    )

    override fun dismiss() {
        model.dismiss()
    }

    @Composable
    override fun BottomSheet() {
        selectorComponent.BottomSheet()
    }
}