package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.blockbook.converter.BlockBookUtxoFlow
import com.tangem.data.txhistory.blockbook.converter.isFungible
import com.tangem.data.txhistory.blockbook.converter.isPartyOf
import com.tangem.data.txhistory.blockbook.converter.claimedReward
import com.tangem.data.txhistory.blockbook.converter.isSendingCoin
import com.tangem.data.txhistory.blockbook.converter.isSentBy
import com.tangem.data.txhistory.blockbook.converter.recipient
import com.tangem.data.txhistory.blockbook.converter.sender
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkToken
import com.tangem.domain.models.network.TxInfo
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.XrpTransaction
import java.math.BigDecimal

/** One movement of an asset with an amount, as one record of the provider says it; the amount may be unreadable */
internal data class BlockpitMovement(
    val asset: String,
    val assetKey: String,
    val amount: BigDecimal?,
    val isOutgoing: Boolean,
    val isCoin: Boolean,
    val counterparty: String?,
    val source: BlockpitLegSource,
) {

    fun toLeg(): BlockpitLeg? = amount?.takeIf { it.signum() > 0 }?.let { positiveAmount ->
        BlockpitLeg(
            asset = asset,
            amount = positiveAmount,
            isCoin = isCoin,
            isOutgoing = isOutgoing,
            counterparty = counterparty,
            source = source,
        )
    }
}

internal fun coinMovement(
    coin: CryptoCurrency.Coin,
    amount: BigDecimal?,
    isOutgoing: Boolean,
    counterparty: String?,
    source: BlockpitLegSource,
) = BlockpitMovement(
    asset = coin.symbol,
    assetKey = "",
    amount = amount,
    isOutgoing = isOutgoing,
    isCoin = true,
    counterparty = counterparty,
    source = source,
)

/** What the app calls the token goes before what its record says; a token nobody names goes by its contract */
private fun assetOf(token: SdkToken, symbolOf: (contract: String) -> String?): String =
    symbolOf(token.contractAddress)?.takeIf(String::isNotBlank) ?: token.symbol.ifBlank { token.contractAddress }

/**
 * What the report needs to know of a transaction, whichever provider it comes from: who signed it, how it ended, what
 * method it called and what moved. Each provider's model is read into it by its own `of`, as that provider says it.
 *
 * @property hasCall the address signed the transaction or is its direct recipient; a payout made by someone else's
 * transaction (a gasless transfer) has none
 * @property sender who sent what came in, as far as the records say
 * @property suspiciousToken a token received that the provider rates as spam
 */
@Suppress("LongParameterList")
internal data class BlockpitInfo(
    val hash: String,
    val timestampMillis: Long,
    val hasCall: Boolean,
    val isSignedByUs: Boolean,
    val isFailed: Boolean,
    val isContractCreation: Boolean,
    val isSelfTransfer: Boolean,
    val methodId: String?,
    val methodName: String?,
    val movements: List<BlockpitMovement>,
    val sender: String?,
    val suspiciousToken: SuspiciousToken?,
) {

    data class SuspiciousToken(val symbol: String, val reputation: String)

    companion object {

        /** @param symbolOf what the app calls the token at a contract, `null` leaves it to the record */
        fun of(
            tx: EtherscanTransaction,
            coin: CryptoCurrency.Coin,
            symbolOf: (contract: String) -> String? = { null },
        ): BlockpitInfo {
            val call = tx.call
            val isFailed = call?.status == TxInfo.TransactionStatus.Failed
            val isSelfTransfer = call?.let { it.to.equals(it.from, ignoreCase = true) } == true

            return BlockpitInfo(
                hash = tx.hash,
                timestampMillis = tx.timestampMillis,
                hasCall = call != null,
                isSignedByUs = call?.isOutgoing == true,
                isFailed = isFailed,
                isContractCreation = call?.let { it.to == null } == true,
                isSelfTransfer = isSelfTransfer,
                methodId = tx.methodId,
                methodName = tx.functionName.toMethodName(),
                movements = etherscanMovements(
                    tx = tx,
                    coin = coin,
                    isFailed = isFailed,
                    isSelfTransfer = isSelfTransfer,
                    symbolOf = symbolOf,
                ),
                sender = call?.takeIf { !it.isOutgoing }?.from
                    ?: tx.tokenTransfers.firstOrNull { !it.isOutgoing }?.from
                    ?: tx.internalTransfers.firstOrNull { !it.isOutgoing }?.from,
                suspiciousToken = tx.tokenTransfers.firstOrNull {
                    !it.isOutgoing && it.reputation != null && it.reputation != EtherscanTransaction.Reputation.Neutral
                }?.let { SuspiciousToken(symbol = it.token.symbol, reputation = it.reputation.toString()) },
            )
        }

        /** @param symbolOf what the app calls the token at a contract, `null` leaves it to the record */
        fun of(
            tx: BlockBookTransaction,
            address: String,
            coin: CryptoCurrency.Coin,
            symbolOf: (contract: String) -> String? = { null },
        ): BlockpitInfo {
            val call = tx.call

            return if (call != null) {
                accountInfo(tx = tx, call = call, address = address, coin = coin, symbolOf = symbolOf)
            } else {
                utxoInfo(tx, address, coin)
            }
        }

        fun of(
            tx: SolanaTransaction,
            address: String,
            coin: CryptoCurrency.Coin,
            symbolOf: (mint: String) -> String?,
        ): BlockpitInfo = solanaInfo(tx = tx, address = address, coin = coin, symbolOf = symbolOf)

        /** @param symbolOf what the app calls the issued currency of a contract, `null` leaves it to its own code */
        fun of(
            tx: XrpTransaction,
            address: String,
            coin: CryptoCurrency.Coin,
            symbolOf: (contract: String) -> String? = { null },
        ): BlockpitInfo = xrpInfo(tx = tx, address = address, coin = coin, symbolOf = symbolOf)

        private fun etherscanMovements(
            tx: EtherscanTransaction,
            coin: CryptoCurrency.Coin,
            isFailed: Boolean,
            isSelfTransfer: Boolean,
            symbolOf: (String) -> String?,
        ): List<BlockpitMovement> = buildList {
            val call = tx.call
            if (call != null && !isFailed && !isSelfTransfer) {
                val counterparty = counterparty(call.isOutgoing, call.from, call.to)
                add(
                    coinMovement(
                        coin = coin,
                        amount = call.value,
                        isOutgoing = call.isOutgoing,
                        counterparty = counterparty,
                        source = BlockpitLegSource.Call,
                    ),
                )
            }
            tx.internalTransfers
                .filter { it.status != TxInfo.TransactionStatus.Failed }
                .forEach { transfer ->
                    val counterparty = counterparty(transfer.isOutgoing, transfer.from, transfer.to)
                    add(
                        coinMovement(
                            coin = coin,
                            amount = transfer.amount,
                            isOutgoing = transfer.isOutgoing,
                            counterparty = counterparty,
                            source = BlockpitLegSource.Internal,
                        ),
                    )
                }
            tx.tokenTransfers.forEach { transfer ->
                add(
                    BlockpitMovement(
                        asset = assetOf(transfer.token, symbolOf),
                        assetKey = transfer.token.contractAddress.lowercase(),
                        amount = transfer.amount,
                        isOutgoing = transfer.isOutgoing,
                        isCoin = false,
                        counterparty = counterparty(transfer.isOutgoing, transfer.from, transfer.to),
                        source = BlockpitLegSource.Token,
                    ),
                )
            }
        }

        /**
         * An Ethereum network or Tron: the one input is the sender and the one output the recipient. The coin moves only
         * in a transaction of the address's own, and only for a transfer or a call of a smart contract; a transfer to
         * itself moves nothing. An NFT is no movement: the report has no column for it. The claim of the rewards of the
         * votes is the one Tron contract with a coin of its own: the reward comes to the balance, and it is income.
         */
        private fun accountInfo(
            tx: BlockBookTransaction,
            call: BlockBookTransaction.Call,
            address: String,
            coin: CryptoCurrency.Coin,
            symbolOf: (String) -> String?,
        ): BlockpitInfo {
            val sender = tx.sender()
            val recipient = tx.recipient()
            val isParty = tx.isPartyOf(address)
            val isSignedByUs = tx.isSentBy(address)
            val isFailed = call.status == TxInfo.TransactionStatus.Failed
            val canSendCoin = tx.tron?.isSendingCoin != false
            val isSelfTransfer = isParty && canSendCoin && sender.equals(recipient, ignoreCase = true)
            val selector = call.methodId

            return BlockpitInfo(
                hash = tx.txid,
                timestampMillis = tx.timestampMillis,
                hasCall = isParty,
                isSignedByUs = isSignedByUs,
                isFailed = isFailed,
                isContractCreation = call.createdContract != null,
                isSelfTransfer = isSelfTransfer,
                methodId = selector,
                methodName = call.methodName?.takeIf { selector != null }.toMethodName(),
                movements = buildList {
                    val isMovingCoin = sender != null && isParty && canSendCoin
                    if (isMovingCoin && !isFailed && !isSelfTransfer) {
                        val counterparty = counterparty(isSignedByUs, sender, recipient)
                        add(
                            coinMovement(
                                coin = coin,
                                amount = tx.value,
                                isOutgoing = isSignedByUs,
                                counterparty = counterparty,
                                source = BlockpitLegSource.Call,
                            ),
                        )
                    }
                    addAll(
                        accountSideMovements(
                            tx = tx,
                            coin = coin,
                            claimsReward = isSignedByUs && !isFailed,
                            symbolOf = symbolOf,
                        ),
                    )
                },
                sender = sender?.takeIf { isParty && !isSignedByUs }
                    ?: tx.tokenTransfers.firstOrNull { !it.isOutgoing }?.from
                    ?: tx.internalTransfers.firstOrNull { !it.isOutgoing }?.from,
                suspiciousToken = null,
            )
        }

        private fun accountSideMovements(
            tx: BlockBookTransaction,
            coin: CryptoCurrency.Coin,
            claimsReward: Boolean,
            symbolOf: (String) -> String?,
        ): List<BlockpitMovement> = buildList {
            tx.internalTransfers.forEach { transfer ->
                val counterparty = counterparty(transfer.isOutgoing, transfer.from, transfer.to)
                add(
                    coinMovement(
                        coin = coin,
                        amount = transfer.amount,
                        isOutgoing = transfer.isOutgoing,
                        counterparty = counterparty,
                        source = BlockpitLegSource.Internal,
                    ),
                )
            }
            tx.tron?.claimedReward?.takeIf { claimsReward }?.let { reward ->
                add(
                    coinMovement(
                        coin = coin,
                        amount = reward,
                        isOutgoing = false,
                        counterparty = null,
                        source = BlockpitLegSource.Reward,
                    ),
                )
            }
            tx.tokenTransfers.filter { it.isFungible }.forEach { transfer ->
                add(
                    BlockpitMovement(
                        asset = assetOf(transfer.token, symbolOf),
                        assetKey = transfer.token.contractAddress.lowercase(),
                        amount = transfer.amount,
                        isOutgoing = transfer.isOutgoing,
                        isCoin = false,
                        counterparty = counterparty(transfer.isOutgoing, transfer.from, transfer.to),
                        source = BlockpitLegSource.Token,
                    ),
                )
            }
        }

        /**
         * A UTXO chain: no sender and recipient, so what moved is the net flow of the address, see [BlockBookUtxoFlow]:
         * what it sent to other addresses, to the first of them, or what it received. A transaction that gave back to
         * the address all it took moved nothing and only paid the fee.
         */
        private fun utxoInfo(tx: BlockBookTransaction, address: String, coin: CryptoCurrency.Coin): BlockpitInfo {
            val flow = BlockBookUtxoFlow.of(tx, address)
            val isSelfTransfer = flow.isOutgoing && flow.recipient == null
            val firstInput = tx.inputs.firstOrNull()?.addresses?.firstOrNull()

            return BlockpitInfo(
                hash = tx.txid,
                timestampMillis = tx.timestampMillis,
                hasCall = flow.ownInputsCount > 0 || flow.ownOutputsCount > 0,
                isSignedByUs = flow.isOutgoing,
                isFailed = false,
                isContractCreation = false,
                isSelfTransfer = isSelfTransfer,
                methodId = null,
                methodName = null,
                movements = when {
                    isSelfTransfer -> emptyList()
                    flow.isOutgoing -> listOf(
                        coinMovement(
                            coin = coin,
                            amount = flow.sent,
                            isOutgoing = true,
                            counterparty = flow.recipient,
                            source = BlockpitLegSource.Utxo,
                        ),
                    )
                    else -> listOf(
                        coinMovement(
                            coin = coin,
                            amount = flow.ownOut,
                            isOutgoing = false,
                            counterparty = firstInput,
                            source = BlockpitLegSource.Utxo,
                        ),
                    )
                },
                sender = firstInput.takeIf { !flow.isOutgoing },
                suspiciousToken = null,
            )
        }

        private fun counterparty(isOutgoing: Boolean, from: String?, to: String?): String? =
            if (isOutgoing) to else from

        private fun String?.toMethodName(): String? = this?.substringBefore('(')?.trim()?.takeIf(String::isNotEmpty)
    }
}