package com.tangem.features.polymarket.impl.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.polymarket.impl.onboarding.model.PolymarketOnboardingModel
import com.tangem.features.polymarket.impl.onboarding.model.PolymarketOnboardingParams
import com.tangem.features.polymarket.impl.onboarding.ui.PolymarketOnboardingScreen
import com.tangem.features.polymarket.impl.onboarding.walletchoice.PolymarketWalletChoiceComponent
import com.tangem.features.polymarket.impl.onboarding.walletchoice.model.PolymarketWalletChoiceModel

/**
 * Entry gate of the feature.
 *

 * assisted factory — its model is resolved from the model map by [getOrCreateModel].
 *
 * @param params the model reads them back out of its params container, so they must be handed over here.
 */
internal class PolymarketOnboardingComponent(
    appComponentContext: AppComponentContext,
    params: PolymarketOnboardingParams,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val model: PolymarketOnboardingModel = getOrCreateModel(params = params)

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = null,
        handleBackButton = false,
        childFactory = ::bottomSheetChild,
    )

    init {
        lifecycle.doOnResume { model.setHeroVideoRunning(isRunning = true) }
        lifecycle.doOnPause { model.setHeroVideoRunning(isRunning = false) }
    }

    private fun bottomSheetChild(
        config: PolymarketOnboardingBottomSheetConfig,
        componentContext: ComponentContext,
    ): ComposableBottomSheetComponent = when (config) {
        PolymarketOnboardingBottomSheetConfig.WalletChoice -> PolymarketWalletChoiceComponent(
            appComponentContext = childByContext(componentContext),
            params = PolymarketWalletChoiceModel.Params(callback = model),
            portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
        )
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        val heroVideo by model.heroVideoState.collectAsStateWithLifecycle()
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        PolymarketOnboardingScreen(
            state = state,
            heroVideo = heroVideo.surface,
            onCloseClick = model::onCloseClick,
            modifier = modifier,
        )
        bottomSheet.child?.instance?.BottomSheet()
    }
}