package com.tangem.data.txhistory.blockbook.converter

import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookInternalTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookOutputEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTokenTransferEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTronVoteEntity
import com.tangem.store.datasource.txhistory.blockbook.db.entity.BlockBookTxEntity
import com.tangem.utils.converter.Converter
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.util.concurrent.TimeUnit

/**
 * Puts the rows of a transaction together into a [BlockBookTransaction] of [address], newest first. A token transfer
 * whose token cannot be read is left out; a transaction is never left out.
 *
 * The order inside a block is the order BlockBook listed the transactions in, newest first.
 *
 * @param address the address the rows were loaded for
 * @param coinDecimals decimals of the coin of the chain
 */
internal class BlockBookTransactionConverter(
    private val address: String,
    private val coinDecimals: Int,
) : Converter<BlockBookTransactionConverter.Rows, List<BlockBookTransaction>> {

    data class Rows(
        val transactions: List<BlockBookTxEntity>,
        val inputs: List<BlockBookInputEntity>,
        val outputs: List<BlockBookOutputEntity>,
        val tokenTransfers: List<BlockBookTokenTransferEntity>,
        val internalTransfers: List<BlockBookInternalTransferEntity>,
        val votes: List<BlockBookTronVoteEntity>,
    )

    override fun convert(value: Rows): List<BlockBookTransaction> {
        val inputs = value.inputs.groupBy { it.txid }
        val outputs = value.outputs.groupBy { it.txid }
        val tokenTransfers = value.tokenTransfers.groupBy { it.txid }
        val internalTransfers = value.internalTransfers.groupBy { it.txid }
        val votes = value.votes.groupBy { it.txid }
        var unreadableTokenTransfers = 0

        val ordered = value.transactions.sortedWith(
            compareByDescending<BlockBookTxEntity> { it.blockHeight }.thenBy { it.listPosition }.thenBy { it.txid },
        )

        val transactions = ordered.map { tx ->
            val transfers = tokenTransfers[tx.txid].orEmpty().sortedBy { it.position }
            val readTransfers = transfers.mapNotNull { it.toTokenTransfer() }
            unreadableTokenTransfers += transfers.size - readTransfers.size

            BlockBookTransaction(
                txid = tx.txid,
                blockHeight = tx.blockHeight,
                timestampMillis = TimeUnit.SECONDS.toMillis(tx.blockTimeSeconds),
                confirmations = tx.confirmations,
                value = tx.value.toCoinAmount(),
                fee = tx.fees.toCoinAmount(),
                inputs = inputs[tx.txid].orEmpty().sortedBy { it.n }.map { it.toInput() },
                outputs = outputs[tx.txid].orEmpty().sortedBy { it.n }.map { it.toOutput() },
                tokenTransfers = readTransfers,
                internalTransfers = internalTransfers[tx.txid].orEmpty()
                    .sortedBy { it.position }
                    .map { it.toInternalTransfer() },
                call = tx.toCall(),
                tron = tx.toTron(votes[tx.txid].orEmpty().sortedBy { it.position }),
            )
        }

        if (unreadableTokenTransfers > 0) {
            TangemLogger.e("BlockBook: $unreadableTokenTransfers token transfers of an unreadable token are left out")
        }
        return transactions
    }

    private fun BlockBookInputEntity.toInput() = BlockBookTransaction.Input(
        n = n,
        addresses = addresses.toAddressList(),
        isAddress = isAddress,
        isOwn = isOwn,
        value = value?.toCoinAmount(),
        previousTxid = previousTxid,
        previousVout = previousVout,
    )

    private fun BlockBookOutputEntity.toOutput() = BlockBookTransaction.Output(
        n = n,
        addresses = addresses.toAddressList(),
        isAddress = isAddress,
        isOwn = isOwn,
        value = value?.toCoinAmount(),
        isSpent = isSpent,
    )

    private fun BlockBookTokenTransferEntity.toTokenTransfer(): BlockBookTransaction.TokenTransfer? {
        val decimals = tokenDecimals ?: return null
        val contract = contractAddress?.ifEmpty { null } ?: return null
        return BlockBookTransaction.TokenTransfer(
            from = fromAddress,
            to = toAddress,
            token = SdkToken(
                name = tokenName.orEmpty(),
                symbol = tokenSymbol.orEmpty(),
                contractAddress = contract,
                decimals = decimals,
            ),
            standard = standard,
            amount = if (isFungible()) value?.toAmount(decimals) else null,
            multiTokenValues = multiTokenValues.toMultiTokenValues(),
            isOutgoing = fromAddress.equals(address, ignoreCase = true),
        )
    }

    private fun BlockBookInternalTransferEntity.toInternalTransfer() = BlockBookTransaction.InternalTransfer(
        from = fromAddress,
        to = toAddress,
        amount = value?.toCoinAmount(),
        type = type,
        isOutgoing = fromAddress.equals(address, ignoreCase = true),
    )

    private fun BlockBookTxEntity.toCall(): BlockBookTransaction.Call? {
        val status = evmStatus?.let { toStatus(it) } ?: return null
        return BlockBookTransaction.Call(
            status = status,
            error = error?.ifEmpty { null },
            nonce = nonce,
            gasLimit = gasLimit,
            gasUsed = gasUsed,
            gasPrice = gasPrice?.toBigIntegerOrNull(),
            effectiveGasPrice = effectiveGasPrice?.toBigIntegerOrNull(),
            maxFeePerGas = maxFeePerGas?.toBigIntegerOrNull(),
            maxPriorityFeePerGas = maxPriorityFeePerGas?.toBigIntegerOrNull(),
            baseFeePerGas = baseFeePerGas?.toBigIntegerOrNull(),
            type = evmType,
            createdContract = createdContract?.ifEmpty { null },
            methodId = methodId,
            methodName = methodName,
            callData = input?.takeUnless { it.isEmpty() || it == EMPTY_CALL_DATA },
        )
    }

    private fun BlockBookTxEntity.toTron(votes: List<BlockBookTronVoteEntity>): BlockBookTransaction.Tron? {
        if (tronContractType == null && tronOperation == null) return null
        return BlockBookTransaction.Tron(
            contractType = tronContractType,
            operation = tronOperation,
            resource = tronResource,
            result = tronResult,
            stakeAmount = tronStakeAmount?.toCoinAmount(),
            unstakeAmount = tronUnstakeAmount?.toCoinAmount(),
            delegateAmount = tronDelegateAmount?.toCoinAmount(),
            delegateTo = tronDelegateTo,
            claimedVoteReward = tronClaimedVoteReward?.toCoinAmount(),
            withdrawnUnfreeze = tronWithdrawnUnfreeze?.toCoinAmount(),
            bandwidthUsage = tronBandwidthUsage?.toLongOrNull(),
            bandwidthFee = tronBandwidthFee?.toCoinAmount(),
            energyUsage = tronEnergyUsage?.toLongOrNull(),
            energyUsageTotal = tronEnergyUsageTotal?.toLongOrNull(),
            energyFee = tronEnergyFee?.toCoinAmount(),
            feeLimit = tronFeeLimit?.toCoinAmount(),
            totalFee = tronTotalFee?.toCoinAmount(),
            votes = votes.map { BlockBookTransaction.Tron.Vote(it.validatorAddress, it.voteCount?.toLongOrNull()) },
        )
    }

    private fun toStatus(evmStatus: Int): TxInfo.TransactionStatus? = when (evmStatus) {
        STATUS_OK -> TxInfo.TransactionStatus.Confirmed
        STATUS_FAILURE -> TxInfo.TransactionStatus.Failed
        STATUS_PENDING -> TxInfo.TransactionStatus.Unconfirmed
        else -> null
    }

    private fun String.toCoinAmount(): BigDecimal? = toAmount(coinDecimals)

    private fun String.toAmount(decimals: Int): BigDecimal? = toBigDecimalOrNull()?.movePointLeft(decimals)

    private fun String?.toList(): List<String> = this?.split(LIST_SEPARATOR)?.filter(String::isNotEmpty).orEmpty()

    private fun String?.toAddressList(): List<String> = toList()

    private fun String?.toMultiTokenValues(): List<BlockBookTransaction.MultiTokenValue> = toList().map { pair ->
        val value = pair.substringAfter(MULTI_TOKEN_VALUE_SEPARATOR, missingDelimiterValue = "")
        BlockBookTransaction.MultiTokenValue(
            id = pair.substringBefore(MULTI_TOKEN_VALUE_SEPARATOR),
            value = value.toBigIntegerOrNull(),
        )
    }

    private fun BlockBookTokenTransferEntity.isFungible(): Boolean = standard !in NON_FUNGIBLE_STANDARDS

    private companion object {
        const val STATUS_OK = 1
        const val STATUS_FAILURE = 0
        const val STATUS_PENDING = -1
        const val EMPTY_CALL_DATA = "0x"
        val NON_FUNGIBLE_STANDARDS = setOf("ERC721", "ERC1155")
    }
}