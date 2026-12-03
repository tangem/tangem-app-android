package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateEmitter
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.positions.placing
import java.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

class ReportPolymarketOrderUseCase(
    private val store: PolymarketHeldPositionsStore,
    private val positionsUpdateEmitter: PredictionPositionsUpdateEmitter,
    private val clock: Clock = Clock.systemUTC(),
) {

    operator fun invoke(userWalletId: UserWalletId, order: PolymarketPlacedOrder) {
        val isMatchedBuy = order.side == PredictionOrderSide.BUY && order.fill != PolymarketPlacedOrder.Fill.Unconfirmed
        val awaited = if (isMatchedBuy) MATCHED_BUY_AWAITED else AWAITED
        val until = clock.instant() + awaited.toJavaDuration()
        store.update(userWalletId) { it.placing(order = order, until = until) }
        positionsUpdateEmitter.triggerUpdate(userWalletId = userWalletId)
    }

    private companion object {
        val AWAITED = 30.seconds
        val MATCHED_BUY_AWAITED = 120.seconds
    }
}