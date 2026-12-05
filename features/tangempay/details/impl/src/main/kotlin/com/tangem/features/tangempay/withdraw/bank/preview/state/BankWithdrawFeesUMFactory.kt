package com.tangem.features.tangempay.withdraw.bank.preview.state

import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.combinedReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees.formatPercentageFee
import com.tangem.features.tangempay.common.MoonpayEurDisclaimerLinks
import com.tangem.features.tangempay.details.impl.R
import com.tangem.features.tangempay.withdraw.bank.amount.state.formatFiat
import com.tangem.features.tangempay.withdraw.bank.amount.state.totalFeeText
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawCharge
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeeRowUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.FeesUM
import com.tangem.features.tangempay.withdraw.bank.preview.state.TangemPayBankWithdrawPreviewUM.PoweredByUM
import com.tangem.utils.StringsSigns.TILDE_SIGN
import com.tangem.utils.extensions.orZero
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal
import java.util.Currency

internal class BankWithdrawFeesUMFactory(private val onProviderClick: () -> Unit) {

    fun create(
        destination: OfframpDestination,
        charge: BankWithdrawCharge?,
        networkFee: BigDecimal,
        networkName: String,
        railTitle: TextReference,
    ): FeesUM {
        val currency = Currency.getInstance(destination.fee.currency)
        val networkFeeText = networkFee.formatFiat(currency).approximateUnless(isExact = false)
        val total = charge?.feesTotalText(networkFee = networkFee, currency = currency)
        if (destination.rail == BankRail.SEPA) {
            return FeesUM(
                rows = createMoonpayFeeRows(
                    fee = destination.fee,
                    charge = charge,
                    railTitle = railTitle,
                    networkFeeText = networkFeeText,
                ),
                total = total,
                poweredBy = PoweredByUM(
                    provider = MoonpayEurDisclaimerLinks.BRAND,
                    onClick = onProviderClick,
                ),
            )
        }
        return FeesUM(
            rows = persistentListOf(
                FeeRowUM(
                    label = destination.railFeeLabel(railTitle),
                    value = charge?.let { it.railFee.formatFiat(currency).approximateUnless(it.isRailFeeExact) },
                ),
                FeeRowUM(
                    label = resourceReference(R.string.money_account_send_fees_network, wrappedList(networkName)),
                    value = networkFeeText,
                ),
            ),
            total = total,
        )
    }

    private fun createMoonpayFeeRows(
        fee: OfframpFee,
        charge: BankWithdrawCharge?,
        railTitle: TextReference,
        networkFeeText: String,
    ): ImmutableList<FeeRowUM> {
        val currency = Currency.getInstance(fee.currency)
        return persistentListOf(
            FeeRowUM(
                label = resourceReference(
                    id = R.string.money_account_send_fees_transaction_fee,
                    formatArgs = wrappedList(fee.percentage.formatPercentageFee()),
                ),
                value = charge?.let { knownCharge ->
                    val transactionFee = knownCharge.railFee - fee.fixedPartOf(knownCharge.railFee)
                    val isExact = knownCharge.isRailFeeExact || transactionFee.signum() == 0
                    transactionFee.formatFiat(currency).approximateUnless(isExact)
                },
            ),
            FeeRowUM(
                label = resourceReference(R.string.money_account_send_fees_banking_fee, wrappedList(railTitle)),
                value = charge?.let { fee.fixedPartOf(it.railFee).formatFiat(currency) },
            ),
            FeeRowUM(label = resourceReference(R.string.money_account_send_fees_network_fee), value = networkFeeText),
        )
    }

    private fun OfframpDestination.railFeeLabel(railTitle: TextReference): TextReference = if (rail == BankRail.SPEI) {
        combinedReference(railTitle, stringReference(" ${totalFeeText(networkFee = BigDecimal.ZERO)}"))
    } else {
        railTitle
    }
}

private fun BankWithdrawCharge.feesTotalText(networkFee: BigDecimal, currency: Currency): String =
    totalFee(networkFee).formatFiat(currency).approximateUnless(isRailFeeExact)

private val BankWithdrawCharge.isRailFeeExact: Boolean
    get() = when (this) {
        is BankWithdrawCharge.Scheduled -> true
        is BankWithdrawCharge.Quoted -> isRailFeeQuoted
    }

private fun String.approximateUnless(isExact: Boolean): String = if (isExact) this else TILDE_SIGN + this

private val OfframpFee.percentage: BigDecimal
    get() = when (calculationType) {
        FeeCalculationType.FIXED -> BigDecimal.ZERO
        FeeCalculationType.PERCENTAGE -> amount
    }

private fun OfframpFee.fixedPartOf(railFee: BigDecimal): BigDecimal = when (calculationType) {
    FeeCalculationType.FIXED -> railFee
    FeeCalculationType.PERCENTAGE -> fixedAmount.orZero().min(railFee)
}