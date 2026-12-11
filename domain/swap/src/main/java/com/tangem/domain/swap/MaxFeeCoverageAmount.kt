package com.tangem.domain.swap

import java.math.BigDecimal
import java.math.RoundingMode

private val FEE_HEADROOM_SHARE = BigDecimal("0.2")

/**
 * The amount to send for a [quoted] amount when the entered amount and the fee together exceed the balance;
 * [fitsBesideFee] is the balance minus the fee.
 *
 * Without rent the quote is kept while it fits, else it is cut to [fitsBesideFee] minus a fifth of [fee]: gas moves
 * on every fee reload, and without that headroom each small rise pushes the quote over the balance again.
 *
 * With rent ([rentExemption] given, Solana) there is no headroom: like Send, Max drains the account to exactly zero.
 * A quote is kept only while it leaves zero or at least the exemption, since change below it fails the transaction.
 */
fun maxFeeCoverageAmount(
    quoted: BigDecimal,
    fitsBesideFee: BigDecimal,
    fee: BigDecimal,
    decimals: Int,
    rentExemption: BigDecimal?,
): BigDecimal {
    val fits = fitsBesideFee.setScale(decimals, RoundingMode.DOWN)
    if (rentExemption != null) {
        val change = fits - quoted
        val isQuoteKept = change.signum() == 0 || change >= rentExemption
        return if (isQuoteKept) quoted else fits
    }
    if (quoted <= fits) return quoted
    val withHeadroom = (fits - fee * FEE_HEADROOM_SHARE).setScale(decimals, RoundingMode.DOWN)
    return if (withHeadroom.signum() > 0) withHeadroom else fits
}