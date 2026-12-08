package com.tangem.features.tangempay.withdraw.bank.amount.state

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.pluralReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.optionalDecimals
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.formatPercentageFee
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawCharge
import com.tangem.utils.extensions.isPositive
import com.tangem.utils.extensions.orZero
import java.math.BigDecimal
import java.util.Currency

/** The fees catalog names the rail ("ACH", "FedWire"); the built-in labels are the fallback. */
internal fun OfframpDestination.toTitleReference(): TextReference =
    fee.name?.takeIf(String::isNotBlank)?.let(::stringReference) ?: rail.toDefaultTitleReference()

private fun BankRail.toDefaultTitleReference(): TextReference = when (this) {
    BankRail.ACH -> resourceReference(R.string.tangempay_bank_transfer_fee_ach)
    BankRail.WIRE -> resourceReference(R.string.tangempay_bank_transfer_fee_fedwire)
    BankRail.SPEI, BankRail.SEPA -> stringReference(name)
}

/**
 * SPEI settles within minutes; the same-day text belongs to wire, which also reports zero days. SEPA shows the
 * partner's committed time whatever the options report.
 */
internal fun OfframpDestination.toEtaReference(): TextReference = when {
    rail == BankRail.SEPA -> resourceReference(R.string.tangempay_withdraw_bank_eta_sepa)
    rail == BankRail.SPEI && eta.maxDays == 0 -> resourceReference(R.string.tangempay_withdraw_bank_eta_within_minutes)
    else -> eta.toTextReference()
}

private fun OfframpEta.toTextReference(): TextReference = when {
    maxDays == 0 -> resourceReference(R.string.tangempay_withdraw_bank_eta_same_business_day)
    minDays == maxDays -> pluralReference(
        id = R.plurals.tangempay_withdraw_bank_eta_business_days,
        count = maxDays,
        formatArgs = wrappedList(maxDays),
    )
    else -> resourceReference(R.string.tangempay_order_type_delivery_eta_range, wrappedList(minDays, maxDays))
}

internal fun OfframpDestination.totalFeeText(networkFee: BigDecimal): String = when (fee.calculationType) {
    FeeCalculationType.FIXED -> (fee.amount + networkFee).formatFiat(Currency.getInstance(fee.currency))
    FeeCalculationType.PERCENTAGE -> formatPercentageFee(
        percentage = fee.amount,
        fixedAmount = fee.fixedAmount.orZero() + networkFee,
        currencyCode = fee.currency,
    )
}

internal fun OfframpDestination.feeText(amount: BigDecimal?, networkFee: BigDecimal): String =
    if (amount != null && amount.isPositive() && fee.calculationType == FeeCalculationType.PERCENTAGE) {
        BankWithdrawCharge.Scheduled(amount = amount, fee = fee).totalFee(networkFee)
            .formatFiat(Currency.getInstance(fee.currency))
    } else {
        totalFeeText(networkFee)
    }

internal fun BigDecimal.formatFiat(currency: Currency): String = format {
    fiat(fiatCurrencyCode = currency.currencyCode, fiatCurrencySymbol = currency.symbol).optionalDecimals()
}