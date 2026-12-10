package com.tangem.features.polymarket.impl.crypto.model

import com.tangem.domain.polymarket.model.PolymarketCryptoWindowPhase
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.features.polymarket.impl.common.buyPrice
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** What the menu of an outcome on the crypto Up/Down screen offers, before any formatting. */
internal sealed interface PolymarketCryptoQuickBetOption {

    /** @property payout what the stake brings if the outcome wins, fees aside; unknown without a usable price */
    data class Buy(val amount: BigDecimal, val payout: BigDecimal?) : PolymarketCryptoQuickBetOption

    data object CustomAmount : PolymarketCryptoQuickBetOption

    /**
     * @property proceeds what the whole position sells for at the best bid; unknown without a bid
     * @property profit [proceeds] against what the position cost; unknown without a bid or an entry price
     */
    data class CashOut(val proceeds: BigDecimal?, val profit: Profit?) : PolymarketCryptoQuickBetOption

    /** An order for the outcome went out and its position does not show it yet: nothing to cash out for now. */
    data object Confirming : PolymarketCryptoQuickBetOption

    /** @property ratio [amount] as a part of what the position cost */
    data class Profit(val amount: BigDecimal, val ratio: BigDecimal)

    companion object {

        private val AMOUNTS = listOf(BigDecimal(20), BigDecimal(100), BigDecimal(500), BigDecimal(1_000))
        private const val MONEY_DECIMALS = 2

        /**
         * @param buyPrice price the outcome can be bought at; without one nothing is offered to buy
         * @param bestBid the best bid for the outcome, which prices the position
         * @param isConfirming an order for the outcome is not shown by its position yet, so that is not offered
         */
        fun of(
            buyPrice: BigDecimal?,
            bestBid: BigDecimal?,
            position: PolymarketHeldShares?,
            isConfirming: Boolean = false,
        ): List<PolymarketCryptoQuickBetOption> = buildList {
            if (buyPrice != null) {
                AMOUNTS.forEach { amount -> add(Buy(amount = amount, payout = payout(amount, buyPrice))) }
                add(CustomAmount)
            }
            if (isConfirming) {
                add(Confirming)
            } else {
                position?.takeIf { it.size.signum() > 0 }?.let { add(cashOut(position = it, bestBid = bestBid)) }
            }
        }

        private fun payout(amount: BigDecimal, price: BigDecimal): BigDecimal? {
            if (price.signum() <= 0 || price >= BigDecimal.ONE) return null

            return amount.divide(price, MathContext.DECIMAL64)
        }

        private fun cashOut(position: PolymarketHeldShares, bestBid: BigDecimal?): CashOut {
            val bid = bestBid?.takeIf { it.signum() > 0 } ?: return CashOut(proceeds = null, profit = null)
            val proceeds = position.size * bid
            val avgPrice = position.avgPrice?.takeIf { it.signum() > 0 }
                ?: return CashOut(proceeds = proceeds, profit = null)

            val cost = position.size * avgPrice
            val amount = (proceeds - cost).setScale(MONEY_DECIMALS, RoundingMode.HALF_UP)
            return CashOut(
                proceeds = proceeds,
                profit = Profit(amount = amount, ratio = amount.divide(cost, MathContext.DECIMAL64)),
            )
        }
    }
}

/** Whether the user has a stake in the outcome: shares held, or an order the position does not show yet. */
internal fun PolymarketCryptoEventState.Content.hasPrediction(assetId: String): Boolean =
    assetId in confirming || positions[assetId]?.size?.signum() == 1

/** The menu of an outcome of the shown window as it stands now; empty when the outcome has nothing to offer. */
internal fun PolymarketCryptoEventState.Content.quickBetOptions(assetId: String): List<PolymarketCryptoQuickBetOption> {
    if (phase == PolymarketCryptoWindowPhase.ENDED) return emptyList()
    val market = windows.shown.markets.firstOrNull()?.takeIf { it.isAcceptingOrders } ?: return emptyList()
    val outcome = market.outcomes.firstOrNull { it.assetId == assetId } ?: return emptyList()
    val quote = quotes[assetId]

    return PolymarketCryptoQuickBetOption.of(
        buyPrice = quote.buyPrice(restPrice = outcome.probability),
        bestBid = quote?.takeIf { it.status == PolymarketLiveQuote.Status.LIVE }?.bestBid,
        position = positions[assetId],
        isConfirming = assetId in confirming,
    )
}