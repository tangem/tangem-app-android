package com.tangem.features.tangempay.addfunds.bankTransferOnramp.fees

import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.default
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.format.bigdecimal.simple
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.features.tangempay.details.impl.R
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.toImmutableList
import java.math.BigDecimal

internal const val BANK_CREDENTIALS_CURRENCY_CODE = "USD"
private const val EXCHANGE_RATE_ROW_TYPE = "EXCHANGE_RATE"
private const val BANKING_FEE_ROW_TYPE = "BANKING_FEE"
private const val TRANSACTION_FEE_ROW_TYPE = "TRANSACTION_FEE"
private const val EXCHANGE_RATE_DECIMALS = 2

internal object TangemPayRouteFeeUMConverter : Converter<BankCredentials, TangemPayOnrampFeesUM> {

    override fun convert(value: BankCredentials): TangemPayOnrampFeesUM {
        val exchangeRate = value.exchangeRate?.takeIf { value.isSpei }
        val rows = if (value.isSepa) {
            value.toSepaFeeRows()
        } else {
            listOfNotNull(value.toFeeRow(), exchangeRate?.toRateRow())
        }
        return TangemPayOnrampFeesUM.Content(
            rows = rows.toImmutableList(),
            notes = listOfNotNull(
                resourceReference(
                    id = R.string.tangempay_bank_transfer_details_conversion_notice,
                    formatArgs = wrappedList(value.depositCurrencyCode),
                ).takeIf { value.isSpei },
                resourceReference(R.string.tangempay_bank_transfer_details_rate_disclaimer)
                    .takeIf { exchangeRate != null },
            ).toImmutableList(),
        )
    }

    private fun BankCredentials.toFeeRow(): TangemPayOnrampFeesUM.FeeRow? {
        val railName = rail ?: return null
        val fee = depositFee ?: return null
        val currencyCode = fee.currency ?: depositCurrencyCode
        val value = when (fee.calculationType) {
            FeeCalculationType.FIXED -> fee.amount.formatFiatAmount(currencyCode)
            FeeCalculationType.PERCENTAGE -> formatPercentageFee(
                percentage = fee.amount,
                fixedAmount = fee.fixedAmount,
                currencyCode = currencyCode,
            )
        }
        return TangemPayOnrampFeesUM.FeeRow(type = railName, title = stringReference(railName), value = value)
    }

    private fun BankCredentials.toSepaFeeRows(): List<TangemPayOnrampFeesUM.FeeRow> {
        val fee = depositFee ?: return emptyList()
        val currencyCode = fee.currency ?: depositCurrencyCode
        val (fixedAmount, percentage) = when (fee.calculationType) {
            FeeCalculationType.FIXED -> fee.amount to BigDecimal.ZERO
            FeeCalculationType.PERCENTAGE -> (fee.fixedAmount ?: BigDecimal.ZERO) to fee.amount
        }
        return listOf(
            TangemPayOnrampFeesUM.FeeRow(
                type = BANKING_FEE_ROW_TYPE,
                title = resourceReference(R.string.tangempay_bank_transfer_details_banking_fee),
                value = fixedAmount.formatFiatAmount(currencyCode),
            ),
            TangemPayOnrampFeesUM.FeeRow(
                type = TRANSACTION_FEE_ROW_TYPE,
                title = resourceReference(R.string.tangempay_bank_transfer_details_transaction_fee),
                value = percentage.formatPercentageFee(),
            ),
        )
    }

    private fun BankCredentials.ExchangeRate.toRateRow(): TangemPayOnrampFeesUM.FeeRow {
        val formattedRate = rate.format { simple(decimals = EXCHANGE_RATE_DECIMALS).default() }
        return TangemPayOnrampFeesUM.FeeRow(
            type = EXCHANGE_RATE_ROW_TYPE,
            title = resourceReference(R.string.tangempay_bank_transfer_details_exchange_rate),
            value = "1 $base ≈ $formattedRate $quote",
        )
    }
}