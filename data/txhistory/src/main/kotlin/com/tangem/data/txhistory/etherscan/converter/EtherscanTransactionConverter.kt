package com.tangem.data.txhistory.etherscan.converter

import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import java.util.concurrent.TimeUnit

/**
 * Puts the records of the three lists that share a hash into one [EtherscanTransaction] of [address], newest first.
 * Nothing is filtered: a token transfer whose token cannot be read is left out, and a transaction left with nothing
 * goes with it.
 *
 * @param address the address the records were loaded for
 * @param coinDecimals decimals of the coin of the chain
 */
internal class EtherscanTransactionConverter(
    private val address: String,
    private val coinDecimals: Int,
) : Converter<EtherscanTransactionConverter.Rows, List<EtherscanTransaction>> {

    data class Rows(
        val normal: List<EtherscanNormalTxEntity>,
        val token: List<EtherscanTokenTxEntity>,
        val internal: List<EtherscanInternalTxEntity>,
    )

    private class Anchor(val hash: String, val blockNumber: Long, val timestampSeconds: Long)

    private class Ordered(val transaction: EtherscanTransaction, val transactionIndex: Int)

    override fun convert(value: Rows): List<EtherscanTransaction> {
        val normalByHash = value.normal.groupBy { it.hash.lowercase() }
        val tokenByHash = value.token.groupBy { it.hash.lowercase() }
        val internalByHash = value.internal.groupBy { it.hash.lowercase() }
        var unreadableTokenTransfers = 0

        val ordered = (normalByHash.keys + tokenByHash.keys + internalByHash.keys).mapNotNull { hash ->
            val normal = normalByHash[hash].orEmpty()
            val token = tokenByHash[hash].orEmpty()
            val internal = internalByHash[hash].orEmpty()
            val tokenTransfers = token.mapNotNull { it.toTokenTransfer() }
            unreadableTokenTransfers += token.size - tokenTransfers.size
            val call = normal.firstOrNull()?.toCall()
            if (call == null && internal.isEmpty() && tokenTransfers.isEmpty()) return@mapNotNull null

            val anchor = anchorOf(normal, token, internal)
            Ordered(
                transaction = EtherscanTransaction(
                    hash = anchor.hash,
                    blockNumber = anchor.blockNumber,
                    timestampMillis = TimeUnit.SECONDS.toMillis(anchor.timestampSeconds),
                    call = call,
                    internalTransfers = internal.map { it.toInternalTransfer() },
                    tokenTransfers = tokenTransfers,
                ),
                transactionIndex = transactionIndexOf(normal, token, internal),
            )
        }

        if (unreadableTokenTransfers > 0) {
            TangemLogger.e("Etherscan: $unreadableTokenTransfers token transfers of an unreadable token are left out")
        }
        return ordered
            .sortedWith(
                compareByDescending<Ordered> { it.transaction.blockNumber }.thenByDescending { it.transactionIndex },
            )
            .map(Ordered::transaction)
    }

    private fun anchorOf(
        normal: List<EtherscanNormalTxEntity>,
        token: List<EtherscanTokenTxEntity>,
        internal: List<EtherscanInternalTxEntity>,
    ): Anchor = normal.firstOrNull()?.let { Anchor(it.hash, it.blockNumber, it.timestampSeconds) }
        ?: token.firstOrNull()?.let { Anchor(it.hash, it.blockNumber, it.timestampSeconds) }
        ?: internal.first().let { Anchor(it.hash, it.blockNumber, it.timestampSeconds) }

    private fun transactionIndexOf(
        normal: List<EtherscanNormalTxEntity>,
        token: List<EtherscanTokenTxEntity>,
        internal: List<EtherscanInternalTxEntity>,
    ): Int {
        val indexes = normal.map { it.transactionIndex } +
            token.map { it.transactionIndex } +
            internal.map { it.transactionIndex }
        return indexes.firstNotNullOfOrNull { it } ?: NO_TRANSACTION_INDEX
    }

    private fun EtherscanNormalTxEntity.toCall(): EtherscanTransaction.Call {
        val isOutgoing = EtherscanFieldConverter.isOutgoing(from = fromAddress, address = address)
        return EtherscanTransaction.Call(
            from = fromAddress,
            to = toAddress?.ifEmpty { null },
            value = EtherscanFieldConverter.toAmount(raw = value, decimals = coinDecimals),
            isOutgoing = isOutgoing,
            status = EtherscanFieldConverter.toCallStatus(
                isError = isError,
                txReceiptStatus = txReceiptStatus,
                confirmations = confirmations,
            ),
            fee = if (isOutgoing) {
                EtherscanFieldConverter.toPaidFee(
                    gasUsed = gasUsed,
                    gasPrice = gasPrice,
                    l1FeesPaid = l1FeesPaid,
                    fee = fee,
                    decimals = coinDecimals,
                )
            } else {
                null
            },
            methodId = EtherscanFieldConverter.toMethodId(methodId = methodId, input = input),
            functionName = EtherscanFieldConverter.toFunctionName(functionName),
            callData = EtherscanFieldConverter.toCallData(input),
        )
    }

    private fun EtherscanInternalTxEntity.toInternalTransfer() = EtherscanTransaction.InternalTransfer(
        from = fromAddress,
        to = toAddress?.ifEmpty { null },
        amount = EtherscanFieldConverter.toAmount(raw = value, decimals = coinDecimals),
        isOutgoing = EtherscanFieldConverter.isOutgoing(from = fromAddress, address = address),
        type = EtherscanFieldConverter.toInternalType(type = type, callType = callType),
        traceId = traceId ?: callIndex,
        status = EtherscanFieldConverter.toInternalStatus(isError),
    )

    private fun EtherscanTokenTxEntity.toTokenTransfer(): EtherscanTransaction.TokenTransfer? {
        val decimals = tokenDecimal?.toIntOrNull() ?: return null
        val contract = contractAddress?.ifEmpty { null } ?: return null
        return EtherscanTransaction.TokenTransfer(
            from = fromAddress,
            to = toAddress.orEmpty(),
            token = SdkToken(
                name = tokenName.orEmpty(),
                symbol = tokenSymbol.orEmpty(),
                contractAddress = contract,
                decimals = decimals,
            ),
            amount = EtherscanFieldConverter.toAmount(raw = value, decimals = decimals),
            isOutgoing = EtherscanFieldConverter.isOutgoing(from = fromAddress, address = address),
            reputation = EtherscanFieldConverter.toReputation(statusRep),
            methodId = EtherscanFieldConverter.toMethodId(methodId = methodId, input = input),
            functionName = EtherscanFieldConverter.toFunctionName(functionName),
            callData = EtherscanFieldConverter.toCallData(input),
        )
    }

    private companion object {
        const val NO_TRANSACTION_INDEX = -1
    }
}