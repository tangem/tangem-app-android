package com.tangem.domain.txhistory.models

import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import java.math.BigDecimal

/**
 * Everything the three Etherscan lists say about one transaction of an address. A list with nothing for the
 * transaction leaves its part empty; [call] is `null` when the address neither signed the transaction nor is its
 * direct recipient: a gasless transfer, a payout made by someone else's transaction.
 *
 * Fields such as `isOutgoing`, `status` or `fee` are not in the stored records: the converter derives them, and they
 * repeat what the records already say. Amounts are in whole units of the coin or the token, `null` where the record's
 * amount cannot be read.
 *
 * Method fields ([methodId], [functionName], [callData]) are the same transaction's, whichever record carries them. A
 * selector is lowercase with `0x`, an empty value is `null`.
 */
data class EtherscanTransaction(
    val hash: String,
    val blockNumber: Long,
    val timestampMillis: Long,
    val call: Call?,
    val internalTransfers: List<InternalTransfer>,
    val tokenTransfers: List<TokenTransfer>,
) {

    /** The [call] first, then the token transfers; `null` when no record carries it. Internal transfers never do */
    val methodId: String?
        get() = call?.methodId ?: tokenTransfers.firstNotNullOfOrNull(TokenTransfer::methodId)

    val functionName: String?
        get() = call?.functionName ?: tokenTransfers.firstNotNullOfOrNull(TokenTransfer::functionName)

    val callData: String?
        get() = call?.callData ?: tokenTransfers.firstNotNullOfOrNull(TokenTransfer::callData)

    /**
     * The `txlist` record: the transaction itself with its own coin [value].
     *
     * @property fee paid by the address, `null` when someone else signed the transaction
     * @property to `null` for a contract creation
     * @property functionName known to Etherscan only for a verified contract, [methodId] is there regardless
     * @property callData the transaction input, `null` for a plain transfer
     */
    data class Call(
        val from: String,
        val to: String?,
        val value: BigDecimal?,
        val isOutgoing: Boolean,
        val status: TxInfo.TransactionStatus,
        val fee: BigDecimal?,
        val methodId: String?,
        val functionName: String?,
        val callData: String?,
    )

    /**
     * Coin moved by a contract during the transaction: a `txlistinternal` record.
     *
     * @property traceId position of the call in its transaction, `null` where the explorer gives none
     */
    data class InternalTransfer(
        val from: String,
        val to: String?,
        val amount: BigDecimal?,
        val isOutgoing: Boolean,
        val type: String,
        val traceId: String?,
        val status: TxInfo.TransactionStatus,
    )

    /**
     * A `Transfer` event of an ERC-20 token: a `tokentx` record. The token is read from the record, so it is also the
     * token of a contract the caller never asked about.
     *
     * @property reputation Etherscan's rating of the token, `null` on explorers that give none
     * @property methodId the method of the transaction the transfer is in, as the record reports it
     */
    data class TokenTransfer(
        val from: String,
        val to: String,
        val token: SdkToken,
        val amount: BigDecimal?,
        val isOutgoing: Boolean,
        val reputation: Reputation?,
        val methodId: String?,
        val functionName: String?,
        val callData: String?,
    )

    enum class Reputation {
        Unknown,
        Neutral,
        Unsafe,
    }
}