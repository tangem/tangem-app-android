package com.tangem.domain.swap.models

/**
 * Wording of the price impact banner; blocking is decided by the price impact itself.
 * Analytics report every [Moderate] variant as high price impact and every [Severe] one as trade too large.
 */
sealed interface PriceImpactWarning {

    /** The receive value is 50–90% of the send value. */
    enum class Moderate : PriceImpactWarning {
        HIGH_PRICE_IMPACT,
        LIQUIDITY_IMPACT_HIGH_AMOUNT,
        LIQUIDITY_IMPACT_LOW_AMOUNT,
    }

    /** The receive value is below 50% of the send value. */
    enum class Severe : PriceImpactWarning {
        TRADE_TOO_LARGE,
        LIQUIDITY_EXCEEDED,
    }

    companion object {

        /** Above 5000 USD ([isHighAmount]) a severe price impact blocks the swap; below it only warns. */
        fun resolve(isSevere: Boolean, isHighAmount: Boolean, isLiquidityWording: Boolean): PriceImpactWarning {
            return when {
                !isLiquidityWording && isSevere -> Severe.TRADE_TOO_LARGE
                !isLiquidityWording -> Moderate.HIGH_PRICE_IMPACT
                isSevere && isHighAmount -> Severe.TRADE_TOO_LARGE
                isSevere -> Severe.LIQUIDITY_EXCEEDED
                isHighAmount -> Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT
                else -> Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT
            }
        }
    }
}