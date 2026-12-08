package com.tangem.domain.yield.supply

import java.math.BigDecimal
import java.math.RoundingMode

private val FEE_BUFFER_MULTIPLIER: BigDecimal = BigDecimal("1.25")
private val MAX_FEE_PERCENT: BigDecimal = BigDecimal("0.04")

/** The least amount worth supplying: the [fee], with a buffer for its growth, stays within the share a user pays */
fun yieldSupplyMinAmount(fee: BigDecimal, decimals: Int): BigDecimal = fee
    .multiply(FEE_BUFFER_MULTIPLIER)
    .divide(MAX_FEE_PERCENT, decimals, RoundingMode.HALF_UP)
    .stripTrailingZeros()