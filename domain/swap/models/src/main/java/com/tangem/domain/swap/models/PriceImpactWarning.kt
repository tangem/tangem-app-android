package com.tangem.domain.swap.models

/**
 * Wording of the price impact banner. Whether the swap is blocked is decided by the price impact itself, not here.
 *
 * Analytics report every [Moderate] variant as the high price impact notice and every [Severe] one as trade too large.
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

        /**
         * @param isSevere            the receive value is below 50% of the send value
         * @param isHighAmount        the send amount is over the blocking threshold (5000 USD)
         * @param isLiquidityWording  the liquidity impact wording of swap improvements phase 5 is enabled
         */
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