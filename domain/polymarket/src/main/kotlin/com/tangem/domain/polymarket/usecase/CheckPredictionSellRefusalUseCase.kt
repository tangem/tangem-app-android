package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionSellRefusal
import com.tangem.utils.logging.TangemLogger

class CheckPredictionSellRefusalUseCase(
    private val positionsRepository: PolymarketPositionsRepository,
) {

    suspend operator fun invoke(
        addresses: PolymarketAddresses,
        positionId: PolymarketPositionId,
    ): PredictionSellRefusal {
        val position = positionsRepository.getPosition(addresses = addresses, id = positionId).getOrElse { error ->
            TangemLogger.e("Polymarket position being sold could not be re-read after a refused sell: $error")
            return PredictionSellRefusal.Unread
        }

        if (position == null) {
            TangemLogger.e("Polymarket position being sold is no longer held")
            return PredictionSellRefusal.NotHeld
        }

        return PredictionSellRefusal.Held(position = position)
    }
}