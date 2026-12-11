package com.tangem.domain.polymarket.model

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** The reference quote supplies the market's order constraints and signing domain, never the user's amounts. */
class PolymarketLiveBuyTerms private constructor(
    private val reference: PredictionOrderQuote,
    private val market: PolymarketClobMarketInfo,
    val tickSize: BigDecimal,
) {
    private val builderRate = if (reference.notional.signum() > 0 && reference.fees.builder.signum() > 0) {
        reference.fees.builder.divide(reference.notional, BUILDER_RATE_SCALE, RoundingMode.HALF_UP)
    } else {
        BigDecimal.ZERO
    }

    fun isOffTick(price: BigDecimal): Boolean = price.remainder(tickSize).signum() != 0

    fun quote(book: PolymarketBuyBook, amount: BigDecimal, slippagePercent: BigDecimal): PredictionOrderQuote? {
        val stake = amount.setScale(SIZE_SCALE, RoundingMode.DOWN)
        if (stake.signum() <= 0 || slippagePercent !in BigDecimal.ZERO..HUNDRED) return null
        val ask = book.bestAsk ?: return null
        if (ask.signum() <= 0 || ask >= BigDecimal.ONE) return null

        val tolerated = ask * (BigDecimal.ONE + slippagePercent.movePointLeft(2))
        val asks = book.asks
        return if (asks != null && market.feeExponent == 1) {
            depthQuote(asks, stake, tolerated) ?: topQuote(ask, stake, tolerated)
        } else {
            topQuote(ask, stake, tolerated)
        }
    }

    private fun depthQuote(
        asks: List<PolymarketBuyBook.Level>,
        stake: BigDecimal,
        tolerated: BigDecimal,
    ): PredictionOrderQuote? {
        val priceScale = tickSize.scale().coerceIn(1, MAX_PRICE_SCALE)
        val scale = priceScale + SIZE_SCALE
        val cap =
            minOf(tolerated.setScale(priceScale, RoundingMode.UP), MAX_PRICE.setScale(priceScale, RoundingMode.DOWN))
        var left = stake
        var filled = BigDecimal.ZERO
        for ((price, size) in asks) {
            if (price > cap || left.signum() == 0) break
            val taken = minOf(left, price * size)
            filled += taken.divide(price, WALK_SCALE, RoundingMode.DOWN)
            left -= taken
        }
        if (filled.signum() == 0) return null
        val average = (stake - left).divide(filled, priceScale, RoundingMode.HALF_UP)
        if (average.signum() == 0) return null
        val expected = stake.divide(average, scale, RoundingMode.DOWN)
        val fee = (expected * market.feeRate * average * (BigDecimal.ONE - average)).setScale(scale, RoundingMode.UP)
        val builderFee = (stake * builderRate).setScale(scale, RoundingMode.UP)
        return assemble(
            stake = stake,
            average = average,
            cap = cap,
            expected = expected,
            marketFee = fee,
            builderFee = builderFee,
            scale = scale,
            partial = left.signum() > 0,
        )
    }

    private fun topQuote(ask: BigDecimal, stake: BigDecimal, tolerated: BigDecimal): PredictionOrderQuote? {
        val cap =
            minOf(maxOf(tolerated.divide(tickSize, 0, RoundingMode.DOWN) * tickSize, ask), BigDecimal.ONE - tickSize)
        if (cap < ask) return null
        val expected = stake.divide(ask, MathContext.DECIMAL128)
        val curve = try {
            (ask * (BigDecimal.ONE - ask)).pow(market.feeExponent, MathContext.DECIMAL128)
        } catch (_: ArithmeticException) {
            return null
        }
        val fee = expected * market.feeRate * curve
        return assemble(
            stake = stake,
            average = ask,
            cap = cap,
            expected = expected,
            marketFee = roundedFee(fee),
            builderFee = roundedFee(stake * builderRate),
            scale = tickSize.scale() + SIZE_SCALE,
            partial = false,
        )
    }

    @Suppress("LongParameterList")
    private fun assemble(
        stake: BigDecimal,
        average: BigDecimal,
        cap: BigDecimal,
        expected: BigDecimal,
        marketFee: BigDecimal,
        builderFee: BigDecimal,
        scale: Int,
        partial: Boolean,
    ): PredictionOrderQuote {
        val shares = stake.divide(cap, scale, RoundingMode.DOWN)
        val fees = PredictionOrderFees(marketFee, builderFee, marketFee + builderFee)
        val status = when {
            reference.minOrderAmount?.let { stake < it } == true -> PredictionQuoteStatus.BELOW_MIN_ORDER_AMOUNT
            shares < reference.minOrderSize -> PredictionQuoteStatus.BELOW_MIN_ORDER_SIZE
            partial -> PredictionQuoteStatus.PARTIAL
            else -> PredictionQuoteStatus.FULL
        }
        return reference.copy(
            status = status, shares = shares, notional = stake, expectedExecutionAmount = expected,
            averagePrice = average, worstCasePrice = cap, fees = fees, total = stake + fees.total,
            tickSize = tickSize, isLive = true,
        )
    }

    private fun roundedFee(fee: BigDecimal): BigDecimal =
        if (fee < MIN_FEE) BigDecimal.ZERO else fee.setScale(FEE_SCALE, RoundingMode.HALF_UP)

    companion object {
        private const val SIZE_SCALE = 2
        private const val MAX_PRICE_SCALE = 4
        private const val WALK_SCALE = 12
        private const val FEE_SCALE = 5
        private const val BUILDER_RATE_SCALE = 4
        private val MIN_FEE = BigDecimal("0.00001")
        private val MAX_PRICE = BigDecimal("0.999")
        private val HUNDRED = BigDecimal("100")

        fun from(quote: PredictionOrderQuote, market: PolymarketClobMarketInfo): PolymarketLiveBuyTerms? {
            if (quote.side != PredictionOrderSide.BUY || quote.version == PolymarketMarketVersion.UNKNOWN) return null
            if (
                quote.status == PredictionQuoteStatus.MARKET_CLOSED ||
                quote.status == PredictionQuoteStatus.INSUFFICIENT_LIQUIDITY
            ) {
                return null
            }
            val tick = (market.tickSize ?: quote.tickSize).stripTrailingZeros()
            if (tick.signum() <= 0 || tick >= BigDecimal.ONE) return null
            return PolymarketLiveBuyTerms(quote, market, tick)
        }
    }
}