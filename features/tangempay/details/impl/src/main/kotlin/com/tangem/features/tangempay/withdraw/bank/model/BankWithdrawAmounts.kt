package com.tangem.features.tangempay.withdraw.bank.model

import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import java.math.BigDecimal
import java.math.RoundingMode

internal fun OfframpDestination.railFee(amount: BigDecimal): BigDecimal = fee.grossAmountFor(amount) - amount

internal fun OfframpDestination.totalFee(amount: BigDecimal, networkFee: BigDecimal): BigDecimal =
    railFee(amount) + networkFee

internal fun OfframpDestination.totalAmount(amount: BigDecimal, networkFee: BigDecimal): BigDecimal =
    amount + totalFee(amount = amount, networkFee = networkFee)

internal fun OfframpDestination.maxAmountFor(balance: BigDecimal, networkFee: BigDecimal): BigDecimal =
    fee.netAmountFor((balance - networkFee).truncatedToCents())

internal fun OfframpDestination.maxAmountWithin(limit: BigDecimal): BigDecimal =
    if (rail == BankRail.SPEI) fee.netAmountFor(limit) else limit

/** Truncated, not rounded: the balance check runs on the raw amount, so rounding up could overcharge. */
internal fun BigDecimal.truncatedToCents(): BigDecimal = setScale(CENTS_SCALE, RoundingMode.DOWN)

private const val CENTS_SCALE = 2