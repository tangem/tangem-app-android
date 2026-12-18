package com.tangem.data.txhistory.etherscan.converter

import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.EtherscanTransaction
import java.math.BigDecimal

/** The fields of [EtherscanTransaction] that the stored records do not hold and that are worked out from them */
internal object EtherscanFieldConverter {

    private const val TRUE_FLAG = "1"
    private const val HEX_PREFIX = "0x"
    private const val SELECTOR_LENGTH = 8
    private const val CALL_TYPE = "call"

    /** What Etherscan answers in the `input` of a `tokentx` record */
    private const val DEPRECATED_INPUT = "deprecated"

    fun isOutgoing(from: String, address: String): Boolean = from.equals(address, ignoreCase = true)

    /**
     * The rule the history has always had for a `txlist` record: a failure first, then a receipt status settles it,
     * even with no confirmation yet; without one (before Byzantium, or an explorer that does not report it) the
     * transaction is confirmed once a block lies on top of it.
     */
    fun toCallStatus(isError: String?, txReceiptStatus: String?, confirmations: String?): TxInfo.TransactionStatus {
        val confirmationCount = confirmations?.toLongOrNull() ?: 0
        return when {
            isError == TRUE_FLAG -> TxInfo.TransactionStatus.Failed
            txReceiptStatus == TRUE_FLAG -> TxInfo.TransactionStatus.Confirmed
            confirmationCount > 0 -> TxInfo.TransactionStatus.Confirmed
            else -> TxInfo.TransactionStatus.Unconfirmed
        }
    }

    fun toInternalStatus(isError: String?): TxInfo.TransactionStatus =
        if (isError == TRUE_FLAG) TxInfo.TransactionStatus.Failed else TxInfo.TransactionStatus.Confirmed

    fun toReputation(statusRep: String?): EtherscanTransaction.Reputation? = when (statusRep) {
        "0" -> EtherscanTransaction.Reputation.Unknown
        "1" -> EtherscanTransaction.Reputation.Neutral
        "2" -> EtherscanTransaction.Reputation.Unsafe
        else -> null
    }

    /** The selector comes in `0x`-prefixed or bare; the result is lowercase with `0x`, `null` if it is no selector */
    fun toSelector(methodId: String?): String? {
        val hex = methodId?.lowercase()?.removePrefix(HEX_PREFIX).orEmpty()
        return if (hex.length == SELECTOR_LENGTH) HEX_PREFIX + hex else null
    }

    fun toCallData(input: String): String? =
        input.takeIf { it.isNotEmpty() && it != HEX_PREFIX && it != DEPRECATED_INPUT }

    /** The selector of the record, or the first four bytes of the input where an explorer leaves it out */
    fun toMethodId(methodId: String?, input: String): String? =
        toSelector(methodId) ?: toSelector(toCallData(input)?.removePrefix(HEX_PREFIX)?.take(SELECTOR_LENGTH))

    fun toFunctionName(functionName: String?): String? = functionName?.ifBlank { null }

    /** [raw] is in the smallest unit; `null` when it is not a number */
    fun toAmount(raw: String, decimals: Int): BigDecimal? = raw.toBigDecimalOrNull()?.movePointLeft(decimals)

    /**
     * What the transaction cost its sender: zkSync reports it exactly in [fee], and on an OP-stack chain the L1 data
     * fee comes on top of the gas, so `gasUsed * gasPrice` alone is short.
     */
    fun toPaidFee(gasUsed: String, gasPrice: String, l1FeesPaid: String?, fee: String?, decimals: Int): BigDecimal? {
        val wei = fee?.toBigDecimalOrNull() ?: gasFee(gasUsed, gasPrice, l1FeesPaid) ?: return null
        return wei.movePointLeft(decimals)
    }

    /**
     * Blockscout labels a call with `callType` where Etherscan has only `type`; a `delegatecall` carries the value of
     * its caller and moves nothing, so it must not pass for a plain `call`.
     */
    fun toInternalType(type: String, callType: String?): String =
        callType?.takeIf { type == CALL_TYPE && it.isNotEmpty() } ?: type

    private fun gasFee(gasUsed: String, gasPrice: String, l1FeesPaid: String?): BigDecimal? {
        val gas = gasUsed.toBigDecimalOrNull() ?: return null
        val price = gasPrice.toBigDecimalOrNull() ?: return null
        return gas.multiply(price) + (l1FeesPaid?.toBigDecimalOrNull() ?: BigDecimal.ZERO)
    }
}