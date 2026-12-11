package com.tangem.features.polymarket.impl.quickorder

import com.arkivanov.decompose.router.slot.SlotNavigation
import com.arkivanov.decompose.router.slot.activate
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.canCashOut
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.positions.PolymarketHeldOutcomes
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
    private val orderOrigin: PredictionsAnalytics.Origin =
        PredictionsAnalytics.Origin.eventDetails(PredictionsAnalytics.Category.None),
) {

    val quickOrderNavigation = SlotNavigation<PolymarketQuickOrderConfig>()

    @Suppress("LongParameterList")
    fun buy(
        eventTitle: String?,
        eventId: String,
        marketId: String,
        assetId: String,
        market: PolymarketMarket?,
        outcomePresentation: PolymarketOutcomePresentation? = null,
        windowEndMillis: Long? = null,
        orderOrigin: PredictionsAnalytics.Origin = this.orderOrigin,
        analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties(id = eventId),
    ) {
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        if (eventTitle != null && isQuickOrderEnabled()) {
            val order = PlacePredictionComponent.Params.Buy(
                userWalletId = userWalletId,
                eventId = eventId,
                marketId = marketId,
                assetId = assetId,
                closesAtMillis = windowEndMillis,
                market = market,
                outcomePresentation = outcomePresentation,
                orderOrigin = orderOrigin,
                analyticsEvent = analyticsEvent,
            )
            quickOrderNavigation.activate(
                PolymarketQuickOrderConfig(order = order, eventTitle = eventTitle, windowEndMillis = windowEndMillis),
            )
        } else {
            router.push(
                PolymarketRoute.PlacePrediction(
                    userWalletId = userWalletId,
                    eventId = eventId,
                    marketId = marketId,
                    assetId = assetId,
                    market = market,
                    outcomePresentation = outcomePresentation,
                    orderOrigin = orderOrigin,
                    analyticsEvent = analyticsEvent,
                ),
            )
        }
    }

    fun cashOut(
        eventTitle: String,
        held: PolymarketHeldOutcomes,
        assetId: String,
        market: PolymarketMarket,
        outcomePresentation: PolymarketOutcomePresentation? = null,
        analyticsEvent: PredictionsAnalytics.EventProperties = PredictionsAnalytics.EventProperties.Empty,
    ) {
        if (assetId in held.confirming) return
        val position = held.positions[assetId] ?: return
        if (!position.canCashOut(market)) return
        if (regionAccess.isRestricted) return messageSender.send(regionRestrictionsMessage())

        if (isQuickOrderEnabled()) {
            val order = PlacePredictionComponent.Params.Sell(
                userWalletId = userWalletId,
                positionId = position.id,
                marketId = market.id,
                outcomePresentation = outcomePresentation,
                orderOrigin = orderOrigin,
                analyticsEvent = analyticsEvent,
            )
            quickOrderNavigation.activate(
                PolymarketQuickOrderConfig(order = order, eventTitle = eventTitle, windowEndMillis = null),
            )
        } else {
            router.push(
                PolymarketRoute.ClosePosition(
                    userWalletId = userWalletId,
                    positionId = position.id,
                    marketId = market.id,
                    outcomePresentation = outcomePresentation,
                    orderOrigin = orderOrigin,
                    analyticsEvent = analyticsEvent,
                ),
            )
        }
    }
}