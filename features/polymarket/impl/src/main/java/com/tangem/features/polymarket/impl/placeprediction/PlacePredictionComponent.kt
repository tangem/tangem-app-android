package com.tangem.features.polymarket.impl.placeprediction

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.arkivanov.decompose.extensions.compose.stack.Children
import com.arkivanov.decompose.extensions.compose.stack.animation.fade
import com.arkivanov.decompose.extensions.compose.stack.animation.slide
import com.arkivanov.decompose.extensions.compose.stack.animation.stackAnimation
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.stack.StackNavigation
import com.arkivanov.decompose.router.stack.childStack
import com.arkivanov.decompose.router.stack.pop
import com.arkivanov.essenty.backhandler.BackCallback
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.navigation.inner.InnerRouter
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.analytics.toAnalyticsAction
import com.tangem.features.polymarket.impl.placeprediction.amount.PlacePredictionAmountComponent
import com.tangem.features.polymarket.impl.placeprediction.order.PlacePredictionOrderComponent
import com.tangem.features.polymarket.impl.placeprediction.slippage.PlacePredictionSlippageComponent
import com.tangem.features.polymarket.impl.placeprediction.status.PlacePredictionStatusComponent
import com.tangem.features.polymarket.impl.placeprediction.summary.PlacePredictionSummaryComponent
import com.tangem.features.tokenreceive.TokenReceiveComponent
import java.math.BigDecimal

internal class PlacePredictionComponent(
    appComponentContext: AppComponentContext,
    private val tokenReceiveComponentFactory: TokenReceiveComponent.Factory,
    private val params: Params,
    isQuickOrderEnabled: Boolean,
) : ComposableContentComponent, AppComponentContext by appComponentContext {

    private val stackNavigation = StackNavigation<PlacePredictionRoute>()

    private val innerRouter = InnerRouter<PlacePredictionRoute>(
        stackNavigation = stackNavigation,
        popCallback = { onChildBack() },
    )

    private val childStack = childStack(
        key = "placePredictionStack",
        source = stackNavigation,
        serializer = null,
        initialConfiguration = if (isQuickOrderEnabled) PlacePredictionRoute.Order else PlacePredictionRoute.Amount,
        handleBackButton = false,
        childFactory = { configuration, factoryContext ->
            getChildComponent(
                configuration = configuration,
                factoryContext = childByContext(componentContext = factoryContext, router = innerRouter),
            )
        },
    )

    init {
        backHandler.register(BackCallback { onChildBack() })
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val stackValue by childStack.subscribeAsState()

        Children(
            stack = stackValue,
            modifier = modifier,
            animation = stackAnimation { child ->
                if (child.configuration is PlacePredictionRoute.Status) fade() else slide()
            },
        ) { child ->
            child.instance.Content(Modifier.fillMaxSize())
        }
    }

    private fun getChildComponent(
        configuration: PlacePredictionRoute,
        factoryContext: AppComponentContext,
    ): ComposableContentComponent = when (configuration) {
        is PlacePredictionRoute.Amount -> PlacePredictionAmountComponent(
            appComponentContext = factoryContext,
            params = params,
            tokenReceiveComponentFactory = tokenReceiveComponentFactory,
        )
        is PlacePredictionRoute.Order -> PlacePredictionOrderComponent(
            appComponentContext = factoryContext,
            params = params,
            tokenReceiveComponentFactory = tokenReceiveComponentFactory,
        )
        is PlacePredictionRoute.Slippage -> PlacePredictionSlippageComponent(factoryContext, configuration)
        is PlacePredictionRoute.Summary -> PlacePredictionSummaryComponent(factoryContext, configuration.order)
        is PlacePredictionRoute.Status -> PlacePredictionStatusComponent(factoryContext, configuration)
    }

    private fun onChildBack() {
        val step = childStack.value.active.instance as? SubmittingStep
        if (step?.isSubmitting() == true) return

        if (childStack.value.backStack.isEmpty()) {
            router.pop()
        } else {
            stackNavigation.pop()
        }
    }

    sealed interface Params {

        val userWalletId: UserWalletId
        val marketId: String
        val assetId: String
        val side: PredictionOrderSide
        val orderOrigin: PredictionsAnalytics.Origin
        val analyticsEvent: PredictionsAnalytics.EventProperties

        /** End of the order's crypto Up/Down window, when the screen that opens the order has read it. */
        val closesAtMillis: Long?

        val outcomePresentation: PolymarketOutcomePresentation?

        val shouldReturnToMainOnFullClose: Boolean
            get() = false

        val analyticsOrder: PredictionsAnalytics.Order
            get() = PredictionsAnalytics.Order(
                action = side.toAnalyticsAction(),
                origin = orderOrigin,
                event = analyticsEvent,
            )

        /** @property market the market when the opening screen hands it over; the event is then not requested */
        data class Buy(
            override val userWalletId: UserWalletId,
            val eventId: String,
            override val marketId: String,
            override val assetId: String,
            val amount: BigDecimal? = null,
            override val closesAtMillis: Long? = null,
            val market: PolymarketMarket? = null,
            override val outcomePresentation: PolymarketOutcomePresentation? = null,
            override val orderOrigin: PredictionsAnalytics.Origin =
                PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
            override val analyticsEvent: PredictionsAnalytics.EventProperties =
                PredictionsAnalytics.EventProperties(id = eventId),
        ) : Params {

            override val side: PredictionOrderSide = PredictionOrderSide.BUY
        }

        data class Sell(
            override val userWalletId: UserWalletId,
            val positionId: PolymarketPositionId,
            override val marketId: String,
            override val closesAtMillis: Long? = null,
            override val outcomePresentation: PolymarketOutcomePresentation? = null,
            override val orderOrigin: PredictionsAnalytics.Origin = PredictionsAnalytics.Origin.PositionDetails,
            override val analyticsEvent: PredictionsAnalytics.EventProperties =
                PredictionsAnalytics.EventProperties.Empty,
            override val shouldReturnToMainOnFullClose: Boolean = false,
        ) : Params {

            override val assetId: String = positionId.assetId

            override val side: PredictionOrderSide = PredictionOrderSide.SELL
        }
    }
}