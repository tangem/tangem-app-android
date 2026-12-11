package com.tangem.domain.polymarket.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.polymarket.approval.PolymarketContracts
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderValidationError
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

object PredictionOrderQuoteVerifier {

    private const val PERCENT_DECIMALS = 2
    private const val SHARE_STEP_DECIMALS_PER_TICK = 2

    fun verify(
        quote: PredictionOrderQuote,
        request: PredictionOrderQuoteRequest,
    ): Either<PredictionOrderValidationError, Unit> = either {
        ensure(quote.side == request.side) {
            PredictionOrderValidationError.QuoteSideMismatch(quoted = quote.side, requested = request.side)
        }

        val notional = quote.notional.toBaseUnits()
        val shares = quote.shares.toBaseUnits()
        ensure(notional.signum() > 0 && shares.signum() > 0) {
            PredictionOrderValidationError.EmptyLeg(notional = quote.notional, shares = quote.shares)
        }

        val isBuy = quote.side == PredictionOrderSide.BUY
        val given = if (isBuy) notional else shares
        ensure(given <= request.amount.toBaseUnits()) {
            PredictionOrderValidationError.GivesMoreThanRequested(
                given = if (isBuy) quote.notional else quote.shares,
                requested = request.amount,
            )
        }

        ensure(notional <= shares) {
            PredictionOrderValidationError.PriceAboveOne(notional = quote.notional, shares = quote.shares)
        }

        val slippagePercent = request.slippagePercent ?: BigDecimal.ZERO
        val sharesRoundingSlack = if (isBuy) {
            quote.tickSize.movePointLeft(SHARE_STEP_DECIMALS_PER_TICK).toBaseUnits()
        } else {
            BigDecimal.ZERO
        }
        ensure(
            isWithinSlippage(
                notional = notional,
                shares = shares + sharesRoundingSlack,
                quote = quote,
                slippagePercent = slippagePercent,
            ),
        ) {
            PredictionOrderValidationError.PriceBeyondSlippage(
                price = notional.divide(shares, MathContext.DECIMAL64),
                averagePrice = quote.averagePrice,
                slippagePercent = slippagePercent,
            )
        }
    }

    private fun isWithinSlippage(
        notional: BigDecimal,
        shares: BigDecimal,
        quote: PredictionOrderQuote,
        slippagePercent: BigDecimal,
    ): Boolean {
        val allowance = quote.averagePrice * slippagePercent.movePointLeft(PERCENT_DECIMALS) + quote.tickSize

        return when (quote.side) {
            PredictionOrderSide.BUY -> notional <= (quote.averagePrice + allowance) * shares
            PredictionOrderSide.SELL -> notional >= (quote.averagePrice - allowance) * shares
        }
    }

    private fun BigDecimal.toBaseUnits(): BigDecimal =
        movePointRight(PolymarketContracts.COLLATERAL_DECIMALS).setScale(0, RoundingMode.DOWN)
}