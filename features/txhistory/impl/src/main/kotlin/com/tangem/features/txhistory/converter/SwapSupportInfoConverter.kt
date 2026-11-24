package com.tangem.features.txhistory.converter

import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.express.models.ExpressAsset
import com.tangem.domain.express.models.ExpressTransactionAsset
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.utils.converter.Converter
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.format.DateTimeFormatter
import org.joda.time.format.ISODateTimeFormat
import java.math.BigDecimal

/**
 * Builds what the support chat gets about a swap: the swap id and five groups, each one line of `Key: value` pairs
 * joined by `; `.
 *
 * Support reads the groups in the ticket card, and iOS sends the very same lines, so the keys stay in English, their
 * order is fixed, a missing value keeps its key with `-` and a value is cut to what a Usedesk field holds.
 */
internal class SwapSupportInfoConverter : Converter<ExchangeTransaction, SupportChatSwapInfo> {

    override fun convert(value: ExchangeTransaction): SupportChatSwapInfo = SupportChatSwapInfo(
        swapId = value.txId.takeIf(String::isNotBlank)?.limited() ?: MISSING_VALUE,
        details = line(
            "Provider" to value.providerId,
            "Status" to value.status.raw,
            "External TX ID" to value.externalTxId,
            "Created at" to DateTime(value.createdAtMillis, DateTimeZone.UTC).toString(ISO_UTC_FORMATTER),
        ),
        route = line(
            "From" to value.fromAsset.describe(),
            "To" to value.toAsset.describe(),
        ),
        amounts = line(
            "From amount" to value.fromAmount.withDecimals(value.fromAsset.decimals),
            "To amount" to value.toAmount.withDecimals(value.toAsset.decimals),
            "Actual amount" to value.toActualAmount?.toPlain(),
        ),
        hashes = line(
            "Payin hash" to value.payinHash,
            "Payout hash" to value.payoutHash,
        ),
        addresses = line(
            "Payout address" to value.payoutAddress,
            "Refund address" to value.refundAddress,
        ),
    )

    private fun line(vararg pairs: Pair<String, String?>): String =
        pairs.joinToString(separator = PAIR_SEPARATOR) { (key, value) ->
            "$key: ${value?.takeIf(String::isNotBlank) ?: MISSING_VALUE}"
        }.limited()

    private fun String.limited(): String {
        if (codePointCount(0, length) <= MAX_FIELD_LENGTH) return this
        return substring(0, offsetByCodePoints(0, MAX_FIELD_LENGTH))
    }

    private fun ExpressTransactionAsset.describe(): String {
        val symbol = cryptoCurrency?.symbol?.takeIf(String::isNotBlank) ?: MISSING_VALUE
        val network = id.networkId.takeIf(String::isNotBlank) ?: MISSING_VALUE
        return "$symbol / $network / ${contractOrNative()}"
    }

    private fun ExpressTransactionAsset.contractOrNative(): String {
        val contract = id.contractAddress
        val isNative = cryptoCurrency is CryptoCurrency.Coin ||
            contract.isBlank() ||
            contract == ExpressAsset.EMPTY_CONTRACT_ADDRESS_VALUE
        return if (isNative) NATIVE_CONTRACT_VALUE else contract
    }

    private fun BigDecimal.withDecimals(decimals: Int): String = "${toPlain()} (decimals $decimals)"

    private fun BigDecimal.toPlain(): String = stripTrailingZeros().toPlainString()

    private companion object {
        const val PAIR_SEPARATOR = "; "
        const val MISSING_VALUE = "-"
        const val NATIVE_CONTRACT_VALUE = "native"
        const val MAX_FIELD_LENGTH = 255

        val ISO_UTC_FORMATTER: DateTimeFormatter = ISODateTimeFormat.dateTimeNoMillis()
    }
}