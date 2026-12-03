package com.tangem.data.tangempay.util

import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.spend.datasource.tangempay.models.response.BankCredentialsResponse
import com.tangem.spend.datasource.tangempay.models.response.FeesResponse
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.util.Locale

internal class BankCredentialsConverter(
    @RemoveWithToggle(toggleName = "TWI_1778_MONEY_ACCOUNT_MXN_ENABLED") private val isDepositFeeRead: Boolean,
) : Converter<BankCredentialsResponse.Result, BankCredentials> {

    override fun convert(value: BankCredentialsResponse.Result): BankCredentials {
        return BankCredentials(
            type = value.type.orEmpty(),
            beneficiaryName = value.beneficiaryName.orEmpty(),
            beneficiaryAddress = value.beneficiaryAddress.orEmpty(),
            beneficiaryBankName = (value.beneficiaryBankName ?: value.bankName).orEmpty(),
            beneficiaryBankAddress = (value.beneficiaryBankAddress ?: value.bankAddress).orEmpty(),
            accountNumber = value.accountNumber.orEmpty(),
            routingNumber = value.routingNumber.orEmpty(),
            rail = value.rail?.takeIf(String::isNotBlank),
            transferMessage = value.transferMessage?.takeIf(String::isNotBlank),
            depositFee = if (isDepositFeeRead) {
                value.depositFee?.let(::convertDepositFee)
            } else {
                value.legacyFee()?.let(::convertLegacyFee)
            },
            depositLimit = convertDepositLimit(value.depositLimit),
            exchangeRate = convertExchangeRate(value.exchangeRate),
            amountLimits = value.amountLimits?.let(AmountLimitsConverter::convert),
            iban = value.iban?.filterNot(Char::isWhitespace)?.ifEmpty { null },
            bic = value.bic?.takeIf(String::isNotBlank),
            paymentReference = value.paymentReference?.takeIf(String::isNotBlank),
            status = value.status?.let(BankCredentials.Status::fromString),
        )
    }

    private fun convertDepositFee(value: FeesResponse.Fee): BankCredentials.DepositFee? = depositFee(
        calculationType = convertCalculationType(value.calculationType),
        amount = value.amount,
        fixedAmount = value.fixedAmount,
        currency = value.currency,
    )

    private fun convertLegacyFee(value: BankCredentialsResponse.LegacyFee): BankCredentials.DepositFee? = depositFee(
        calculationType = convertLegacyCalculationType(value.type),
        amount = value.amount?.toBigDecimalOrNull(),
    )

    private fun depositFee(
        calculationType: FeeCalculationType?,
        amount: BigDecimal?,
        fixedAmount: BigDecimal? = null,
        currency: String? = null,
    ): BankCredentials.DepositFee? {
        return BankCredentials.DepositFee(
            calculationType = calculationType ?: return null,
            amount = amount ?: return null,
            fixedAmount = fixedAmount,
            currency = currency?.takeIf(String::isNotBlank),
        )
    }

    @Suppress("DEPRECATION")
    private fun BankCredentialsResponse.Result.legacyFee(): BankCredentialsResponse.LegacyFee? = fee

    private fun convertCalculationType(value: String?): FeeCalculationType? =
        FeeCalculationType.entries.firstOrNull { type -> type.name.equals(value, ignoreCase = true) }

    private fun convertLegacyCalculationType(type: String?): FeeCalculationType? {
        return when (type?.uppercase(Locale.US)) {
            FeeCalculationType.FIXED.name, LEGACY_FIXED_TYPE -> FeeCalculationType.FIXED
            FeeCalculationType.PERCENTAGE.name, LEGACY_PERCENTAGE_TYPE -> FeeCalculationType.PERCENTAGE
            else -> null
        }
    }

    private fun convertDepositLimit(value: BankCredentialsResponse.DepositLimit?): BankCredentials.DepositLimit? {
        val amount = value?.amount?.toBigDecimalOrNull() ?: return null
        val period = value.period?.let(BankCredentials.DepositLimit.Period::fromString)
        return BankCredentials.DepositLimit(
            amount = amount,
            period = period ?: BankCredentials.DepositLimit.Period.UNKNOWN,
        )
    }

    private fun convertExchangeRate(value: BankCredentialsResponse.ExchangeRate?): BankCredentials.ExchangeRate? {
        val rate = value?.rate?.toBigDecimalOrNull() ?: return null
        val base = value.base?.takeIf(String::isNotBlank) ?: return null
        val quote = value.quote?.takeIf(String::isNotBlank) ?: return null
        return BankCredentials.ExchangeRate(rate = rate, base = base, quote = quote)
    }
}

private const val LEGACY_FIXED_TYPE = "FLAT"
private const val LEGACY_PERCENTAGE_TYPE = "VARIABLE"