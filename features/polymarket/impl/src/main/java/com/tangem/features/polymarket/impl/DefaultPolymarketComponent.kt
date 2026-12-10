package com.tangem.features.polymarket.impl

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import com.tangem.features.polymarket.impl.common.ui.LocalPolymarketPriceAnimationEnabled
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.decompose.value.subscribe
import com.arkivanov.essenty.lifecycle.subscribe
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.polymarket.api.PolymarketComponent
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.entry.PolymarketEntryComponent
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingActivationComponent
import com.tangem.features.polymarket.impl.fasttrading.PolymarketFastTradingSettingsComponent
import com.tangem.features.polymarket.impl.history.PolymarketHistoryComponent
import com.tangem.features.polymarket.impl.category.PolymarketCategoryComponent
import com.tangem.features.polymarket.impl.main.PolymarketMainComponent
import com.tangem.features.polymarket.impl.model.PolymarketModel
import com.tangem.features.polymarket.impl.navigation.createEventDetailsComponent
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.navigation.settledUserWalletId
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.onboarding.PolymarketOnboardingComponent
import com.tangem.features.polymarket.impl.onboarding.model.PolymarketOnboardingParams
import com.tangem.features.polymarket.impl.onboarding.story.PolymarketOnboardingStoryComponent
import com.tangem.features.polymarket.impl.search.PolymarketSearchComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.polymarket.impl.positions.PolymarketPositionsComponent
import com.tangem.features.polymarket.impl.positiondetails.PolymarketPositionDetailsComponent
import com.tangem.features.polymarket.impl.positionresult.PolymarketPositionResultComponent
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class DefaultPolymarketComponent @AssistedInject constructor(
    @Assisted appComponentContext: AppComponentContext,
    @Assisted private val params: PolymarketComponent.Params,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
    private val polymarketFeatureToggles: PolymarketFeatureToggles,
    private val onboardingStoryComponentFactory: PolymarketOnboardingStoryComponent.Factory,
) : PolymarketComponent, AppComponentContext by appComponentContext {

    private val stackNavigation = StackNavigation<PolymarketRoute>()

    private val innerRouter = InnerRouter<PolymarketRoute>(
        stackNavigation = stackNavigation,
        popCallback = ::onChildBack,
    )

    private val model: PolymarketModel = getOrCreateModel(
        params = params,
        router = innerRouter,
    )

    private val childStack = childStack(
        key = "polymarketStack",
        source = stackNavigation,
        serializer = null,
        initialConfiguration = model.initialRoute,
        handleBackButton = true,
        childFactory = { configuration, factoryContext ->
            getChildComponent(
                configuration = configuration,
                factoryContext = childByContext(
                    componentContext = factoryContext,
                    router = innerRouter,
                ),
            )
        },
    )

    init {
        childStack.subscribe(lifecycle) { stack ->
            model.onSettledWalletChanged(stack.items.map { it.configuration }.settledUserWalletId)
            model.onMainWalletChanged((stack.active.configuration as? PolymarketRoute.Main)?.userWalletId)
        }
        lifecycle.subscribe(
            onStart = { model.onVisibilityChanged(isVisible = true) },
            onStop = { model.onVisibilityChanged(isVisible = false) },
        )
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val childStackValue by childStack.subscribeAsState()

        CompositionLocalProvider(
            LocalPolymarketPriceAnimationEnabled provides polymarketFeatureToggles.isPolymarketPhaseTwoEnabled,
        ) {
            Children(
                stack = childStackValue,
                modifier = modifier,
                animation = stackAnimation { fade() },
            ) { child ->
                child.instance.Content(Modifier.fillMaxSize())
            }
        }
    }

    private fun getChildComponent(
        configuration: PolymarketRoute,
        factoryContext: AppComponentContext,
    ): ComposableContentComponent = when (configuration) {
        is PolymarketRoute.Entry -> PolymarketEntryComponent(
            appComponentContext = factoryContext,
            params = params,
            portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
        )
        is PolymarketRoute.Gate -> createGate(configuration, factoryContext)
        is PolymarketRoute.Main -> {
            model.activateWalletContext(configuration.userWalletId)
            PolymarketMainComponent(
                appComponentContext = factoryContext,
                userWalletId = configuration.userWalletId,
                entrySourceConsumer = model,
                tokenReceiveComponentFactory = tokenReceiveComponentFactory,
            )
        }
        is PolymarketRoute.OnboardingStory -> onboardingStoryComponentFactory.create(
            appComponentContext = factoryContext,
        )
        is PolymarketRoute.Category -> createCategory(configuration, factoryContext)
        is PolymarketRoute.History -> PolymarketHistoryComponent(
            appComponentContext = factoryContext,
            params = PolymarketHistoryComponent.Params(userWalletId = configuration.userWalletId),
        )
        is PolymarketRoute.FastTrading -> createFastTrading(configuration, factoryContext)
        is PolymarketRoute.EventDetails -> configuration.createEventDetailsComponent(
            context = factoryContext,
            toggles = polymarketFeatureToggles,
        )
        is PolymarketRoute.Trade -> createTrade(configuration, factoryContext)
        is PolymarketRoute.Search -> PolymarketSearchComponent(
            appComponentContext = factoryContext,
            params = PolymarketSearchComponent.Params(userWalletId = configuration.userWalletId),
        )
        is PolymarketRoute.Positions -> PolymarketPositionsComponent(
            appComponentContext = factoryContext,
            params = PolymarketPositionsComponent.Params(configuration.userWalletId, configuration.initialTab),
        )
        is PolymarketRoute.PositionDetails -> PolymarketPositionDetailsComponent(
            appComponentContext = factoryContext,
            params = PolymarketPositionDetailsComponent.Params(configuration.userWalletId, configuration.positionId),
        )
        is PolymarketRoute.PositionResult -> PolymarketPositionResultComponent(
            appComponentContext = factoryContext,
            params = PolymarketPositionResultComponent.Params(configuration.userWalletId, configuration.position),
        )
    }

    private fun createGate(configuration: PolymarketRoute.Gate, factoryContext: AppComponentContext) =
        PolymarketOnboardingComponent(
            appComponentContext = factoryContext,
            params = when (configuration) {
                is PolymarketRoute.Welcome -> PolymarketOnboardingParams(
                    userWalletId = null,
                    entrySourceConsumer = model,
                    welcomeSource = configuration.source,
                    walletContextActivator = model,
                )
                is PolymarketRoute.Onboarding -> {
                    // Switch wallet context before child model init sends screen-opened analytics;
                    // childStack.subscribe runs after.
                    model.activateWalletContext(configuration.userWalletId)
                    PolymarketOnboardingParams(userWalletId = configuration.userWalletId, entrySourceConsumer = model)
                }
            },
            portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
        )

    private fun createTrade(configuration: PolymarketRoute.Trade, factoryContext: AppComponentContext) =
        PlacePredictionComponent(
            appComponentContext = factoryContext,
            tokenReceiveComponentFactory = tokenReceiveComponentFactory,
            isQuickOrderEnabled = polymarketFeatureToggles.isPolymarketFastOrdersEnabled,
            params = when (configuration) {
                is PolymarketRoute.ClosePosition -> PlacePredictionComponent.Params.Sell(
                    userWalletId = configuration.userWalletId,
                    positionId = configuration.positionId,
                    marketId = configuration.marketId,
                    closesAtMillis = configuration.closesAtMillis,
                    outcomePresentation = configuration.outcomePresentation,
                    orderOrigin = configuration.orderOrigin,
                    analyticsEvent = configuration.analyticsEvent,
                    shouldReturnToMainOnFullClose = configuration.shouldReturnToMainOnFullClose,
                )
                is PolymarketRoute.PlacePrediction -> PlacePredictionComponent.Params.Buy(
                    userWalletId = configuration.userWalletId,
                    eventId = configuration.eventId,
                    marketId = configuration.marketId,
                    assetId = configuration.assetId,
                    market = configuration.market,
                    outcomePresentation = configuration.outcomePresentation,
                    orderOrigin = configuration.orderOrigin,
                    analyticsEvent = configuration.analyticsEvent,
                )
            },
        )

    private fun createCategory(configuration: PolymarketRoute.Category, factoryContext: AppComponentContext) =
        PolymarketCategoryComponent(
            context = factoryContext,
            params = PolymarketCategoryComponent.Params(
                userWalletId = configuration.userWalletId,
                category = configuration.category,
                subcategoryId = configuration.subcategoryId,
            ),
        )

    private fun createFastTrading(
        configuration: PolymarketRoute.FastTrading,
        factoryContext: AppComponentContext,
    ): ComposableContentComponent = when (configuration) {
        is PolymarketRoute.FastTradingActivation -> PolymarketFastTradingActivationComponent(
            appComponentContext = factoryContext,
            params = PolymarketFastTradingActivationComponent.Params(
                userWalletId = configuration.userWalletId,
                action = configuration.action,
            ),
        )
        is PolymarketRoute.FastTradingSettings -> PolymarketFastTradingSettingsComponent(
            appComponentContext = factoryContext,
            params = PolymarketFastTradingSettingsComponent.Params(userWalletId = configuration.userWalletId),
        )
    }

    private fun onChildBack(onComplete: (Boolean) -> Unit) {
        stackNavigation.pop { isPopped -> if (isPopped) onComplete(true) else router.pop(onComplete) }
    }

    @AssistedFactory
    interface Factory : PolymarketComponent.Factory {
        override fun create(
            context: AppComponentContext,
            params: PolymarketComponent.Params,
        ): DefaultPolymarketComponent
    }
}