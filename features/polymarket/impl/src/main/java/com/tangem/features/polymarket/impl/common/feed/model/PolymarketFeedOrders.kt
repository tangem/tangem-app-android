package com.tangem.features.polymarket.impl.common.feed.model

import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketSportsState
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.common.region.PredictionRegionAccess
import com.tangem.features.polymarket.impl.details.model.quickOrderTitle
import com.tangem.features.polymarket.impl.navigation.PolymarketEventKind
import com.tangem.features.polymarket.impl.navigation.isMatchScreenEnabled
import com.tangem.features.polymarket.impl.navigation.kind
import com.tangem.features.polymarket.impl.quickorder.PolymarketEventOrders

internal class PolymarketFeedOrders(
    userWalletId: UserWalletId,
    router: Router,
    messageSender: UiMessageSender,
    regionAccess: PredictionRegionAccess,
    private val toggles: PolymarketFeatureToggles,
    private val orderOrigin: () -> PredictionsAnalytics.OrderOrigin = {
        PredictionsAnalytics.OrderOrigin.eventDetails(PredictionsAnalytics.Category.None)
    },
) {

    private val orders = PolymarketEventOrders(
        userWalletId = userWalletId,
        router = router,
        messageSender = messageSender,
        regionAccess = regionAccess,
        isQuickOrderEnabled = { true },
    )

    val quickOrderNavigation = orders.quickOrderNavigation

    fun buy(eventId: String, marketId: String, assetId: String) {
        orders.buy(
            eventTitle = null,
            eventId = eventId,
            marketId = marketId,
            assetId = assetId,
            market = null,
            orderOrigin = orderOrigin(),
        )
    }

    fun buyInGame(
        event: PolymarketEvent,
        game: PolymarketSportsState.Game,
        marketId: String,
        assetId: String,
        outcomePresentation: PolymarketOutcomePresentation,
    ) {
        val title = event.markets.find { it.id == marketId }?.quickOrderTitle(eventTitle = event.title) ?: event.title
        orders.buy(
            eventTitle = title.takeIf { opensAsQuickOrder(event, game) },
            eventId = event.id,
            marketId = marketId,
            assetId = assetId,
            market = null,
            outcomePresentation = outcomePresentation,
            orderOrigin = orderOrigin(),
        )
    }

    fun buyInCryptoWindow(event: PolymarketEvent, marketId: String, assetId: String) {
        orders.buy(
            eventTitle = event.title,
            eventId = event.id,
            marketId = marketId,
            assetId = assetId,
            market = null,
            windowEndMillis = event.cryptoWindow?.end?.toEpochMilli(),
            orderOrigin = orderOrigin(),
        )
    }

    private fun opensAsQuickOrder(event: PolymarketEvent, game: PolymarketSportsState.Game): Boolean {
        if (!toggles.isPolymarketFastOrdersEnabled || !toggles.isPolymarketSportsEnabled) return false
        val match = event.kind as? PolymarketEventKind.Match
        val hasMatchScreen = match != null && toggles.isMatchScreenEnabled(match.sport)
        return hasMatchScreen || game.isLive && !game.isEnded
    }
}