package com.tangem.data.txhistory.blockbook.converter

import com.tangem.blockchain.network.blockbook.network.responses.GetAddressResponse
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInternalTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTronVoteEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity
import com.tangem.utils.logging.TangemLogger

/** A transaction as the tables hold it: the row of the transaction and the rows of its parts */
internal data class BlockBookTxRows(
    val tx: BlockBookTxEntity,
    val inputs: List<BlockBookInputEntity>,
    val outputs: List<BlockBookOutputEntity>,
    val tokenTransfers: List<BlockBookTokenTransferEntity>,
    val internalTransfers: List<BlockBookInternalTransferEntity>,
    val votes: List<BlockBookTronVoteEntity>,
)

/** Separates the addresses of an input or an output, and the pairs of ERC-1155 token values */
internal const val LIST_SEPARATOR = ","
internal const val MULTI_TOKEN_VALUE_SEPARATOR = ":"

/**
 * A transaction is stored as BlockBook sent it. It is `null` here only when it has no block: an unconfirmed
 * transaction has no place in the history yet, and comes with a page once it is mined.
 *
 * The token and internal transfers are filtered here, when they are written, and not when they are read, as the
 * Etherscan lists are. Etherscan answers the list of an address with the transfers that have that address on a side,
 * so its tables hold what the explorer gave and the reading picks the tokens of the user. BlockBook answers with the
 * whole transaction: every transfer it made, between any addresses, and a spam transaction lists thousands. On the
 * test addresses 454 of 94 284 token transfers have the address on a side, so keeping them all would make the tables
 * 200 times larger with rows that nobody reads. Only the transfers that have [address] or one of [additionalAddresses]
 * on either side are stored; each keeps the position it has among all the transfers of its transaction, so it keeps
 * its place from load to load.
 *
 * @param address the main address: the one the list was asked for, it keys the rows
 * @param additionalAddresses other addresses whose transfers stay too, for a wallet that has several; none by default
 * @param listPosition the place of the transaction in the list as BlockBook sent it, newest first
 */
internal fun GetAddressResponse.Transaction.toRows(
    blockchain: String,
    address: String,
    additionalAddresses: Collection<String> = emptyList(),
    listPosition: Int = 0,
): BlockBookTxRows? {
    val height = blockHeight?.takeIf { it > 0 } ?: return null
    val ownAddresses = (additionalAddresses + address).mapTo(mutableSetOf()) { it.lowercase() }

    return BlockBookTxRows(
        tx = toTxEntity(blockchain = blockchain, address = address, height = height, listPosition = listPosition),
        inputs = toInputEntities(blockchain = blockchain, address = address),
        outputs = toOutputEntities(blockchain = blockchain, address = address),
        tokenTransfers = toTokenTransferEntities(
            blockchain = blockchain,
            address = address,
            ownAddresses = ownAddresses,
        ),
        internalTransfers = toInternalTransferEntities(
            blockchain = blockchain,
            address = address,
            ownAddresses = ownAddresses,
        ),
        votes = toVoteEntities(blockchain = blockchain, address = address),
    )
}

/**
 * A transaction keeps the place it has in the page, counted from [firstListPosition], whether or not it is stored: the
 * place of an unconfirmed transaction is left empty.
 *
 * @param firstListPosition the place of the first transaction of the page in the whole list
 */
internal fun List<GetAddressResponse.Transaction>.toRows(
    blockchain: String,
    address: String,
    additionalAddresses: Collection<String> = emptyList(),
    firstListPosition: Int = 0,
): List<BlockBookTxRows> {
    val rows = mapIndexedNotNull { index, transaction ->
        transaction.toRows(
            blockchain = blockchain,
            address = address,
            additionalAddresses = additionalAddresses,
            listPosition = firstListPosition + index,
        )
    }
    val unconfirmedCount = size - rows.size
    if (unconfirmedCount > 0) {
        TangemLogger.i("BlockBook: $unconfirmedCount transactions have no block yet and are not stored")
    }
    return rows
}

private fun GetAddressResponse.Transaction.toTxEntity(
    blockchain: String,
    address: String,
    height: Long,
    listPosition: Int,
): BlockBookTxEntity {
    val evm = ethereumSpecific
    val tron = chainExtraData?.payload

    return BlockBookTxEntity(
        blockchain = blockchain,
        address = address,
        txid = txid,
        blockHeight = height,
        listPosition = listPosition,
        blockHash = blockHash,
        blockTimeSeconds = blockTime.toLong(),
        confirmations = confirmations,
        value = value,
        valueIn = valueIn,
        fees = fees,
        evmStatus = evm?.status?.value,
        nonce = evm?.nonce,
        gasLimit = evm?.gasLimit,
        gasUsed = evm?.gasUsed,
        gasPrice = evm?.gasPrice,
        effectiveGasPrice = evm?.effectiveGasPrice,
        maxFeePerGas = evm?.maxFeePerGas,
        maxPriorityFeePerGas = evm?.maxPriorityFeePerGas,
        baseFeePerGas = evm?.baseFeePerGas,
        evmType = evm?.type,
        createdContract = evm?.createdContract,
        error = evm?.error,
        input = evm?.data,
        methodId = evm?.parsedData?.methodId?.ifEmpty { null },
        methodName = evm?.parsedData?.name?.ifEmpty { null },
        tronContractType = tron?.contractType,
        tronOperation = tron?.operation,
        tronResource = tron?.resource,
        tronResult = tron?.result,
        tronStakeAmount = tron?.stakeAmount,
        tronUnstakeAmount = tron?.unstakeAmount,
        tronDelegateAmount = tron?.delegateAmount,
        tronDelegateTo = tron?.delegateTo,
        tronClaimedVoteReward = tron?.claimedVoteReward,
        tronWithdrawnUnfreeze = tron?.withdrawnUnfreeze,
        tronBandwidthUsage = tron?.bandwidthUsage,
        tronBandwidthFee = tron?.bandwidthFee,
        tronEnergyUsage = tron?.energyUsage,
        tronEnergyUsageTotal = tron?.energyUsageTotal,
        tronEnergyFee = tron?.energyFee,
        tronFeeLimit = tron?.feeLimit,
        tronTotalFee = tron?.totalFee,
    )
}

private fun GetAddressResponse.Transaction.toInputEntities(
    blockchain: String,
    address: String,
): List<BlockBookInputEntity> = vin.mapIndexed { index, input ->
    BlockBookInputEntity(
        blockchain = blockchain,
        address = address,
        txid = txid,
        n = input.n ?: index,
        addresses = input.addresses?.joinToString(LIST_SEPARATOR),
        isAddress = input.isAddress,
        isOwn = input.isOwn,
        value = input.value,
        previousTxid = input.txid,
        previousVout = input.vout,
        sequence = input.sequence,
    )
}

private fun GetAddressResponse.Transaction.toOutputEntities(
    blockchain: String,
    address: String,
): List<BlockBookOutputEntity> = vout.mapIndexed { index, output ->
    BlockBookOutputEntity(
        blockchain = blockchain,
        address = address,
        txid = txid,
        n = output.n ?: index,
        addresses = output.addresses?.joinToString(LIST_SEPARATOR),
        isAddress = output.isAddress,
        isOwn = output.isOwn,
        value = output.value,
        isSpent = output.isSpent,
    )
}

private fun GetAddressResponse.Transaction.toTokenTransferEntities(
    blockchain: String,
    address: String,
    ownAddresses: Set<String>,
): List<BlockBookTokenTransferEntity> = tokenTransfers.mapIndexedNotNull { position, transfer ->
    if (!ownAddresses.hasSide(transfer.from, transfer.to)) return@mapIndexedNotNull null

    BlockBookTokenTransferEntity(
        blockchain = blockchain,
        address = address,
        txid = txid,
        position = position,
        standard = transfer.standard ?: transfer.type,
        fromAddress = transfer.from,
        toAddress = transfer.to,
        contractAddress = transfer.contract,
        tokenName = transfer.name,
        tokenSymbol = transfer.symbol,
        tokenDecimals = transfer.decimals,
        value = transfer.value,
        multiTokenValues = transfer.multiTokenValues?.joinToString(LIST_SEPARATOR) {
            "${it.id.orEmpty()}$MULTI_TOKEN_VALUE_SEPARATOR${it.value.orEmpty()}"
        },
    )
}

private fun GetAddressResponse.Transaction.toInternalTransferEntities(
    blockchain: String,
    address: String,
    ownAddresses: Set<String>,
): List<BlockBookInternalTransferEntity> = ethereumSpecific?.internalTransfers.orEmpty()
    .mapIndexedNotNull { position, transfer ->
        if (!ownAddresses.hasSide(transfer.from, transfer.to)) return@mapIndexedNotNull null

        BlockBookInternalTransferEntity(
            blockchain = blockchain,
            address = address,
            txid = txid,
            position = position,
            type = transfer.type,
            fromAddress = transfer.from,
            toAddress = transfer.to,
            value = transfer.value,
        )
    }

private fun GetAddressResponse.Transaction.toVoteEntities(
    blockchain: String,
    address: String,
): List<BlockBookTronVoteEntity> = chainExtraData?.payload?.votes.orEmpty().mapIndexed { position, vote ->
    BlockBookTronVoteEntity(
        blockchain = blockchain,
        address = address,
        txid = txid,
        position = position,
        validatorAddress = vote.address,
        voteCount = vote.count,
    )
}

/** [this] holds the addresses in lower case */
private fun Set<String>.hasSide(from: String, to: String): Boolean = from.lowercase() in this || to.lowercase() in this