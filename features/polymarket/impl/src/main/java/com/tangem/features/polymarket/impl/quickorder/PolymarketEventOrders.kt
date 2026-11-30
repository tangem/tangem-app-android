package com.tangem.features.polymarket.impl.quickorder

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetConverter.canCashOut
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.common.region.regionRestrictionsMessage
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent

internal class PolymarketEventOrders(
    private val userWalletId: UserWalletId,
    private val router: Router,
    private val messageSender: UiMessageSender,
    private val regionAccess: PredictionRegionAccess,
    private val isQuickOrderEnabled: () -> Boolean,
    private val onOrderScreenOpened: (assetId: String, side: PredictionOrderSide) -> Unit,
    private val orderOrigin: PredictionsAnalytics.OrderOrigin =
        PredictionsAnalytics.OrderOrigin.eventDetails(PredictionsAnalytics.Category.None),
) {

    val quickOrderNavigation = SlotNavigation<PolymarketQuickOrderConfig>()

    fun buy(
        eventTitle: String?,
        eventId: String,
        marketId: String,
        assetId: String,
        market: PolymarketMarket?,
        outcomePresentation: PolymarketOutcomePresentation? = null,
    ) {
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        if (eventTitle != null && isQuickOrderEnabled()) {
            val order = PlacePredictionComponent.Params.Buy(
                userWalletId = userWalletId,
                eventId = eventId,
                marketId = marketId,
                assetId = assetId,
                market = market,
                outcomePresentation = outcomePresentation,
                orderOrigin = orderOrigin,
            )
            quickOrderNavigation.activate(
                PolymarketQuickOrderConfig(order = order, eventTitle = eventTitle, windowEndMillis = null),
            )
        } else {
            onOrderScreenOpened(assetId, PredictionOrderSide.BUY)
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = userWalletId,
                    eventId = eventId,
                    marketId = marketId,
                    assetId = assetId,
                    market = market,
                    outcomePresentation = outcomePresentation,
                    orderOrigin = orderOrigin,
                ),
            )
        }
    }

    fun cashOut(eventTitle: String, position: PolymarketHeldShares, market: PolymarketMarket) {
        if (!position.canCashOut(market)) return
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        if (isQuickOrderEnabled()) {
            val order = PlacePredictionComponent.Params.Sell(
                userWalletId = userWalletId,
                positionId = position.id,
                marketId = market.id,
                orderOrigin = orderOrigin,
            )
            quickOrderNavigation.activate(
                PolymarketQuickOrderConfig(order = order, eventTitle = eventTitle, windowEndMillis = null),
            )
        } else {
            onOrderScreenOpened(position.id.assetId, PredictionOrderSide.SELL)
            router.push(
                PolymarketRoute.ClosePosition(
                    userWalletId = userWalletId,
                    positionId = position.id,
                    marketId = market.id,
                    orderOrigin = orderOrigin,
                ),
            )
        }
    }
}