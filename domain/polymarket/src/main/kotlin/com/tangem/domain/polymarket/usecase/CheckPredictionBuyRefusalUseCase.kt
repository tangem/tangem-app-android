package com.tangem.domain.polymarket.usecase

import arrow.core.getOrElse
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PredictionBuyRefusal
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal

class CheckPredictionBuyRefusalUseCase(
    private val getBalance: GetPolymarketBalanceInteractor,
) {

    suspend operator fun invoke(addresses: PolymarketAddresses, total: BigDecimal): PredictionBuyRefusal {
        val balance = getBalance(addresses = addresses).getOrElse { error ->
            TangemLogger.e("Polymarket balance could not be re-read after a refused buy: $error")
            return PredictionBuyRefusal.Unread
        }.balance

        return if (balance < total) {
            PredictionBuyRefusal.CollateralShort(balance = balance)
        } else {
            PredictionBuyRefusal.CollateralEnough(balance = balance)
        }
    }
}