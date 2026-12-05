package com.tangem.domain.tangempay.model

import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
data class BankCredentials(
    val type: String,
    val beneficiaryName: String,
    val beneficiaryAddress: String,
    val beneficiaryBankName: String,
    val beneficiaryBankAddress: String,
    val accountNumber: String,
    val routingNumber: String,
    val rail: String?,
    val transferMessage: String?,
    val depositFee: DepositFee?,
    val depositLimit: DepositLimit?,
    val exchangeRate: ExchangeRate? = null,
    val amountLimits: AmountLimits? = null,
    val iban: String? = null,
    val bic: String? = null,
    val paymentReference: String? = null,
    val status: Status? = null,
) {

    val isSpei: Boolean
        get() = rail.equals(SPEI_RAIL, ignoreCase = true)

    val isSepa: Boolean
        get() = rail.equals(SEPA_RAIL, ignoreCase = true) || type.equals(SEPA_TYPE, ignoreCase = true)

    val depositCurrencyCode: String
        get() = when {
            isSpei -> MXN_CURRENCY_CODE
            isSepa -> EUR_CURRENCY_CODE
            else -> USD_CURRENCY_CODE
        }

    val canTakeDeposits: Boolean
        get() = if (isSepa) status == Status.ACTIVE && !iban.isNullOrEmpty() else accountNumber.isNotBlank()

    enum class Status {
        ACTIVE,
        PENDING,
        CLOSED,
        UNKNOWN,
        ;

        companion object {
            fun fromString(value: String) = when (value.uppercase(Locale.US)) {
                "ACTIVE" -> ACTIVE
                "PENDING" -> PENDING
                "CLOSED" -> CLOSED
                else -> UNKNOWN
            }
        }
    }

    @Serializable
    data class DepositFee(
        val calculationType: FeeCalculationType,
        val amount: SerializedBigDecimal,
        val fixedAmount: SerializedBigDecimal? = null,
        val currency: String? = null,
    )

    @Serializable
    data class DepositLimit(
        val amount: SerializedBigDecimal,
        val period: Period,
    ) {
        enum class Period {
            DAY,
            UNKNOWN,
            ;

            companion object {
                fun fromString(value: String) = when (value.uppercase(Locale.US)) {
                    "DAY" -> DAY
                    else -> UNKNOWN
                }
            }
        }
    }

    @Serializable
    data class ExchangeRate(
        val rate: SerializedBigDecimal,
        val base: String,
        val quote: String,
    )

    private companion object {
        const val SPEI_RAIL = "SPEI"
        const val SEPA_RAIL = "SEPA"
        const val SEPA_TYPE = "sepa"
        const val MXN_CURRENCY_CODE = "MXN"
        const val EUR_CURRENCY_CODE = "EUR"
        const val USD_CURRENCY_CODE = "USD"
    }
}