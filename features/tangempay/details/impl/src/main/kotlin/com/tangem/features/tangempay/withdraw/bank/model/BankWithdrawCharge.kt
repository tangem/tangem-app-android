package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * What the issuer takes for one withdrawal: [amount] reaches the bank and [sourceAmount] is sent to the issuer. The
 * network fee stays outside: it goes to the relayer, and only a Money account pays it.
 */
internal sealed interface BankWithdrawCharge {

    val amount: BigDecimal
    val sourceAmount: BigDecimal
    val railFee: BigDecimal

    fun totalFee(networkFee: BigDecimal): BigDecimal = railFee + networkFee

    fun total(networkFee: BigDecimal): BigDecimal = sourceAmount + networkFee

    data class Scheduled(override val amount: BigDecimal, val fee: OfframpFee) : BankWithdrawCharge {
        override val sourceAmount: BigDecimal = fee.grossAmountFor(amount)
        override val railFee: BigDecimal get() = sourceAmount - amount
    }

    /**
     * A quote that locked the source amount the app asked for at the scheduled tariff. [railFee] is the fee the quote
     * states, within a cent of what its tariff charges; a quote without a fee keeps the app's estimate.
     */
    class Quoted private constructor(val requested: Scheduled, val quote: BankOfframpQuote) : BankWithdrawCharge {
        override val amount: BigDecimal get() = requested.amount
        override val sourceAmount: BigDecimal get() = quote.sourceAmount
        override val railFee: BigDecimal get() = quote.feeAmount ?: requested.railFee
        val isRailFeeQuoted: Boolean get() = quote.feeAmount != null

        companion object {
            fun of(requested: Scheduled, quote: BankOfframpQuote): Quoted? = Quoted(requested, quote).takeIf {
                quote.isPricedAt(requested.sourceAmount) && quote.fee.chargesLike(requested.fee)
            }
        }
    }
}

internal fun BankOfframpQuote.isPricedAt(requestedSourceAmount: BigDecimal): Boolean {
    if (sourceAmount.compareTo(requestedSourceAmount) != 0) return false
    val quotedFee = feeAmount ?: return true
    return (quotedFee - fee.amountFor(sourceAmount)).abs() <= FEE_ROUNDING_TOLERANCE
}

internal fun OfframpFee.chargesLike(other: OfframpFee): Boolean = calculationType == other.calculationType &&
    amount.compareTo(other.amount) == 0 &&
    (fixedAmount ?: BigDecimal.ZERO).compareTo(other.fixedAmount ?: BigDecimal.ZERO) == 0 &&
    currency.equals(other.currency, ignoreCase = true)

internal fun BankWithdrawDraft.scheduledCharge(): BankWithdrawCharge.Scheduled? {
    val amount = amount ?: return null
    val destination = destination ?: return null
    return BankWithdrawCharge.Scheduled(amount = amount.truncatedToCents(), fee = destination.fee)
}

internal fun BankWithdrawDraft.charge(quote: BankOfframpQuote?): BankWithdrawCharge? {
    val scheduled = scheduledCharge() ?: return null
    return quote?.let { BankWithdrawCharge.Quoted.of(requested = scheduled, quote = it) } ?: scheduled
}

internal fun OfframpDestination.maxAmountFor(balance: BigDecimal, networkFee: BigDecimal): BigDecimal =
    fee.netAmountFor((balance - networkFee).truncatedToCents())

internal fun OfframpDestination.maxAmountWithin(limit: BigDecimal): BigDecimal = when (rail) {
    BankRail.SPEI, BankRail.SEPA -> fee.netAmountFor(limit)
    BankRail.ACH, BankRail.WIRE -> limit
}

internal val BankWithdrawSourceAccount.isNetworkFeeCharged: Boolean
    get() = when (this) {
        is BankWithdrawSourceAccount.Payment -> false
        is BankWithdrawSourceAccount.Money -> true
    }

/** Truncated, not rounded: the balance check runs on the raw amount, so rounding up could overcharge. */
internal fun BigDecimal.truncatedToCents(): BigDecimal = setScale(CENTS_SCALE, RoundingMode.DOWN)

private const val CENTS_SCALE = 2
private val FEE_ROUNDING_TOLERANCE = BigDecimal("0.01")