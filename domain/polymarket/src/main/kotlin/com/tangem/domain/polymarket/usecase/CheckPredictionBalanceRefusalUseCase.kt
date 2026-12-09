package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionBalanceRefusal
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

class CheckPredictionBalanceRefusalUseCase(
    private val getBalance: GetPolymarketBalanceInteractor,
    private val positionsRepository: PolymarketPositionsRepository,
) {

    suspend fun forBuy(addresses: PolymarketAddresses, total: BigDecimal): PredictionBalanceRefusal {
        val balance = getBalance(addresses = addresses).getOrElse { error ->
            logger.e("The balance could not be re-read after a refusal: $error")
            return PredictionBalanceRefusal.Unread
        }.balance

        return if (balance < total) {
            PredictionBalanceRefusal.CollateralShort(balance = balance)
        } else {
            PredictionBalanceRefusal.CollateralEnough(balance = balance)
        }
    }

    suspend fun forSell(addresses: PolymarketAddresses, positionId: PolymarketPositionId): PredictionBalanceRefusal {
        val position = positionsRepository.getPosition(addresses = addresses, id = positionId).getOrElse { error ->
            logger.e("The position being sold could not be re-read after a refusal: $error")
            return PredictionBalanceRefusal.Unread
        }

        if (position == null) logger.e("The position being sold is no longer held")

        return PredictionBalanceRefusal.Position(position = position)
    }

    private companion object {
        val logger = TangemLogger.withTag(tag = "CheckPredictionBalanceRefusalUseCase")
    }
}