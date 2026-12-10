package com.tangem.data.txhistory.etherscan.converter

import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.EtherscanInternalTransaction
import com.tangem.blockchain.transactionhistory.blockchains.polygon.network.PolygonTransaction
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanInternalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanNormalTxEntity
import com.tangem.store.datasource.txhistory.etherscan.db.entity.EtherscanTokenTxEntity
import com.tangem.utils.logging.TangemLogger

/**
 * The records of the explorer lists are stored as they were sent, minus `confirmations`. A record is `null` here only
 * when it cannot be placed in a block: with no block number or time it has no place in the history.
 *
 * A record of `tokentx` and `txlistinternal` is keyed by its [position] among the records of the same transaction, as
 * the explorer sent them; the list functions count it.
 */
internal fun PolygonTransaction.toNormalTxEntity(chainId: Long, address: String): EtherscanNormalTxEntity? {
    val block = blockNumber?.toLongOrNull() ?: return null
    val time = timeStamp.toLongOrNull() ?: return null
    return EtherscanNormalTxEntity(
        chainId = chainId,
        address = address,
        blockNumber = block,
        transactionIndex = transactionIndex?.toIntOrNull(),
        timestampSeconds = time,
        hash = hash,
        fromAddress = from,
        toAddress = to,
        value = value,
        contractAddress = contractAddress,
        isError = isError,
        txReceiptStatus = txReceiptStatus,
        confirmations = confirmations,
        gasUsed = gasUsed,
        gasPrice = gasPrice,
        l1FeesPaid = l1FeesPaid,
        fee = fee,
        input = input,
        methodId = methodId,
        functionName = functionName,
    )
}

internal fun PolygonTransaction.toTokenTxEntity(
    chainId: Long,
    address: String,
    position: Int,
): EtherscanTokenTxEntity? {
    val block = blockNumber?.toLongOrNull() ?: return null
    val time = timeStamp.toLongOrNull() ?: return null
    return EtherscanTokenTxEntity(
        chainId = chainId,
        address = address,
        blockNumber = block,
        transactionIndex = transactionIndex?.toIntOrNull(),
        timestampSeconds = time,
        hash = hash,
        fromAddress = from,
        toAddress = to,
        contractAddress = contractAddress,
        value = value,
        tokenName = tokenName,
        tokenSymbol = tokenSymbol,
        tokenDecimal = tokenDecimal,
        statusRep = statusRep,
        input = input,
        methodId = methodId,
        functionName = functionName,
        position = position,
    )
}

internal fun EtherscanInternalTransaction.toInternalTxEntity(
    chainId: Long,
    address: String,
    position: Int,
): EtherscanInternalTxEntity? {
    val block = blockNumber.toLongOrNull() ?: return null
    val time = timeStamp.toLongOrNull() ?: return null
    val transactionHash = txHash ?: return null
    return EtherscanInternalTxEntity(
        chainId = chainId,
        address = address,
        blockNumber = block,
        transactionIndex = transactionIndex?.toIntOrNull(),
        timestampSeconds = time,
        hash = transactionHash,
        fromAddress = from,
        toAddress = to,
        value = value,
        type = type,
        callType = callType,
        isError = isError,
        traceId = traceId,
        callIndex = index,
        position = position,
    )
}

internal fun List<PolygonTransaction>.toNormalTxEntities(
    chainId: Long,
    address: String,
): List<EtherscanNormalTxEntity> =
    mapNotNullReportingSkipped(list = "txlist") { it.toNormalTxEntity(chainId = chainId, address = address) }

internal fun List<PolygonTransaction>.toTokenTxEntities(chainId: Long, address: String): List<EtherscanTokenTxEntity> {
    val positions = mutableMapOf<String, Int>()
    return mapNotNullReportingSkipped(list = "tokentx") {
        it.toTokenTxEntity(chainId = chainId, address = address, position = positions.nextPosition(it.hash))
    }
}

internal fun List<EtherscanInternalTransaction>.toInternalTxEntities(
    chainId: Long,
    address: String,
): List<EtherscanInternalTxEntity> {
    val positions = mutableMapOf<String, Int>()
    return mapNotNullReportingSkipped(list = "txlistinternal") { record ->
        val hash = record.txHash
        record.toInternalTxEntity(
            chainId = chainId,
            address = address,
            position = if (hash == null) 0 else positions.nextPosition(hash),
        )
    }
}

/** Every record takes a place, one the converter then drops included, so a record keeps its place from load to load */
private fun MutableMap<String, Int>.nextPosition(hash: String): Int {
    val position = getOrDefault(hash, 0)
    this[hash] = position + 1
    return position
}

private inline fun <T, R> List<T>.mapNotNullReportingSkipped(list: String, transform: (T) -> R?): List<R> {
    val entities = mapNotNull(transform)
    val skippedCount = size - entities.size
    if (skippedCount > 0) {
        TangemLogger.e("Etherscan $list: $skippedCount records cannot be placed in a block and are not stored")
    }
    return entities
}