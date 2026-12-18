package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.blockbook.converter.BlockBookUtxoFlow
import com.tangem.data.txhistory.blockbook.converter.isPartyOf
import com.tangem.data.txhistory.solana.converter.SolanaPrograms
import com.tangem.data.txhistory.solana.converter.SolanaWalletFlow
import com.tangem.data.txhistory.xrp.converter.XrpWalletFlow
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Assumed
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Understood
import com.tangem.data.txhistory.csv.blockpit.BlockpitCertainty.Unclear
import com.tangem.data.txhistory.csv.blockpit.BlockpitRemarkTexts as Texts
import com.tangem.domain.txhistory.models.BlockBookTransaction
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.SolanaTransaction
import com.tangem.domain.txhistory.models.XrpAmount
import com.tangem.domain.txhistory.models.XrpLedgerNode
import com.tangem.domain.txhistory.models.XrpTransaction
import java.util.Locale

/**
 * What the comment of a row says about where its transaction came from: the provider, how the provider's answer for it
 * is built, and whatever only that provider's chains have to say. What the transaction did does not depend on it.
 *
 * @property provider the name of the provider, the third line of the comment
 * @property structureLine how the answer is built: the parts of the transaction the provider sent
 * @property hasMethods the chain has calls with methods; a line about the method is no use on one that has none
 * @property extraLines more lines of the provider's own, after the method
 * @property remarks the remarks that only this provider's chains need, after the rest
 */
internal data class BlockpitSource(
    val provider: String,
    val structureLine: String,
    val hasMethods: Boolean = true,
    val extraLines: List<String> = emptyList(),
    val remarks: List<BlockpitRemark> = emptyList(),
) {

    companion object {

        const val ETHERSCAN = "Etherscan"
        const val BLOCKBOOK = "BlockBook"
        const val ALCHEMY = "Alchemy"
        const val XRPL = "XRP Ledger (rippled)"

        private const val MAX_LISTED_VOTES = 5
        private const val MAX_LISTED_PROGRAMS = 5

        fun etherscan(transaction: EtherscanTransaction) =
            BlockpitSource(provider = ETHERSCAN, structureLine = callStructure(transaction))

        /**
         * @param transaction the transaction as BlockBook sent it
         * @param address the address the transaction was loaded for
         */
        fun blockBook(transaction: BlockBookTransaction, address: String): BlockpitSource {
            val tron = transaction.tron

            return when {
                tron != null -> tronSource(transaction, tron, address)
                transaction.call != null -> BlockpitSource(
                    provider = BLOCKBOOK,
                    structureLine = callStructure(transaction, address),
                )
                else -> utxoSource(transaction, address)
            }
        }

        /**
         * @param transaction the transaction as the node sent it
         * @param address the wallet the transaction was loaded for
         */
        fun solana(transaction: SolanaTransaction, address: String): BlockpitSource {
            val flow = SolanaWalletFlow.of(transaction, address)
            val rent = (flow.solChangeWithoutRent - flow.solChange).abs()
            val stakeTypes = flow.stakeTypes.joinToString(separator = ", ")

            return BlockpitSource(
                provider = ALCHEMY,
                structureLine = String.format(
                    Locale.ROOT,
                    Texts.SOLANA_STRUCTURE_LINE,
                    transaction.instructions.size,
                    transaction.instructions.sumOf { it.innerInstructions.size },
                    flow.tokenChanges.size,
                ),
                hasMethods = false,
                extraLines = listOfNotNull(
                    solanaPrograms(flow)?.let { String.format(Locale.ROOT, Texts.SOLANA_PROGRAMS_LINE, it) },
                    stakeTypes.takeIf { it.isNotEmpty() }
                        ?.let { String.format(Locale.ROOT, Texts.SOLANA_STAKE_LINE, it) },
                ),
                remarks = buildList {
                    if (flow.hasMovement) add(BlockpitRemark(Assumed, Texts.SOLANA_FLOW_REMARK))
                    if (rent.signum() != 0) {
                        add(
                            BlockpitRemark(
                                Assumed,
                                String.format(Locale.ROOT, Texts.SOLANA_RENT_REMARK, BlockpitCsv.formatAmount(rent)),
                            ),
                        )
                    }
                },
            )
        }

        /**
         * @param transaction the transaction as the node sent it
         * @param address the account the transaction was loaded for
         */
        fun xrp(transaction: XrpTransaction, address: String): BlockpitSource {
            val flow = XrpWalletFlow.of(transaction, address)
            val nodes = transaction.nodes

            return BlockpitSource(
                provider = XRPL,
                structureLine = String.format(
                    Locale.ROOT,
                    Texts.XRP_STRUCTURE_LINE,
                    transaction.transactionType ?: Texts.NO_VALUE,
                    transaction.result ?: Texts.NO_VALUE,
                    nodes.count { it is XrpLedgerNode.AccountRoot },
                    nodes.count { it is XrpLedgerNode.RippleState },
                    nodes.count { it is XrpLedgerNode.Offer },
                ),
                hasMethods = false,
                extraLines = listOfNotNull(
                    transaction.destinationTag?.let { String.format(Locale.ROOT, Texts.XRP_DESTINATION_TAG_LINE, it) },
                    transaction.sourceTag?.let { String.format(Locale.ROOT, Texts.XRP_SOURCE_TAG_LINE, it) },
                    transaction.parentBatchId?.let {
                        String.format(Locale.ROOT, Texts.XRP_BATCH_LINE, BlockpitCsv.shortenAddress(it))
                    },
                ),
                remarks = buildList {
                    if (flow.isFailed) {
                        add(
                            BlockpitRemark(
                                Understood,
                                String.format(Locale.ROOT, Texts.XRP_FAILED_REMARK, transaction.result),
                            ),
                        )
                    }
                    if (flow.hasMovement) add(BlockpitRemark(Assumed, Texts.XRP_FLOW_REMARK))
                    if (flow.isAccountCreated) add(BlockpitRemark(Understood, Texts.XRP_ACTIVATION_REMARK))
                    if (flow.isSigner && !flow.isFailed && transaction.isConversion()) {
                        add(BlockpitRemark(Understood, Texts.XRP_CONVERSION_REMARK))
                    }
                },
            )
        }

        /** A payment that spends one currency to deliver another: the recipient's currency is not the sender's */
        private fun XrpTransaction.isConversion(): Boolean {
            val spent = sendMax?.let(::currencyOf) ?: return false
            val delivered = amount?.let(::currencyOf) ?: return false

            return spent != delivered
        }

        private fun currencyOf(amount: XrpAmount): String = when (amount) {
            is XrpAmount.Xrp -> "XRP"
            is XrpAmount.Issued -> "${amount.currency}.${amount.issuer}"
        }

        /** The programs that did the work, by name when the rules know it; the accounts' housekeeping is left out */
        private fun solanaPrograms(flow: SolanaWalletFlow): String? = flow.programIds
            .filter { it !in SolanaPrograms.infrastructure && it != SolanaPrograms.STAKE }
            .take(MAX_LISTED_PROGRAMS)
            .joinToString(separator = ", ") { SolanaPrograms.nameOf(it) ?: BlockpitCsv.shortenAddress(it) }
            .takeIf { it.isNotEmpty() }

        private fun callStructure(transaction: BlockBookTransaction, address: String): String = String.format(
            Locale.ROOT,
            Texts.STRUCTURE_LINE,
            if (transaction.isPartyOf(address)) Texts.CALL_PRESENT else Texts.NO_VALUE,
            transaction.internalTransfers.size,
            transaction.tokenTransfers.size,
        )

        private fun callStructure(transaction: EtherscanTransaction): String = String.format(
            Locale.ROOT,
            Texts.STRUCTURE_LINE,
            if (transaction.call == null) Texts.NO_VALUE else Texts.CALL_PRESENT,
            transaction.internalTransfers.size,
            transaction.tokenTransfers.size,
        )

        private fun tronSource(
            transaction: BlockBookTransaction,
            tron: BlockBookTransaction.Tron,
            address: String,
        ): BlockpitSource {
            val lines = buildList {
                add(
                    String.format(
                        Locale.ROOT,
                        Texts.TRON_CONTRACT_LINE,
                        tron.contractType ?: Texts.NO_VALUE,
                        tron.operation ?: Texts.NO_VALUE,
                    ),
                )
                add(
                    String.format(
                        Locale.ROOT,
                        Texts.TRON_RESOURCES_LINE,
                        tron.bandwidthUsage?.toString() ?: Texts.NO_VALUE,
                        (tron.energyUsageTotal ?: tron.energyUsage)?.toString() ?: Texts.NO_VALUE,
                        tron.totalFee?.let(BlockpitCsv::formatAmount) ?: Texts.NO_VALUE,
                    ),
                )
                amounts(tron)?.let { add(String.format(Locale.ROOT, Texts.TRON_AMOUNTS_LINE, it)) }
                if (tron.votes.isNotEmpty()) add(String.format(Locale.ROOT, Texts.TRON_VOTES_LINE, votes(tron)))
            }

            return BlockpitSource(
                provider = BLOCKBOOK,
                structureLine = callStructure(transaction, address),
                extraLines = lines,
            )
        }

        /** The amounts a staking contract names; none of them is a leg of the transaction, so the comment keeps them */
        private fun amounts(tron: BlockBookTransaction.Tron): String? = listOfNotNull(
            tron.stakeAmount?.let { Texts.TRON_AMOUNT_STAKE to it },
            tron.unstakeAmount?.let { Texts.TRON_AMOUNT_UNSTAKE to it },
            tron.withdrawnUnfreeze?.let { Texts.TRON_AMOUNT_WITHDRAWN to it },
            tron.delegateAmount?.let { Texts.TRON_AMOUNT_DELEGATE to it },
            tron.claimedVoteReward?.let { Texts.TRON_AMOUNT_REWARD to it },
        ).takeIf { it.isNotEmpty() }
            ?.joinToString(separator = ", ") { (title, amount) -> "$title ${BlockpitCsv.formatAmount(amount)}" }

        private fun votes(tron: BlockBookTransaction.Tron): String = tron.votes.take(MAX_LISTED_VOTES)
            .joinToString(separator = ", ") { vote ->
                String.format(
                    Locale.ROOT,
                    Texts.TRON_VOTE_ENTRY,
                    vote.validatorAddress?.let(BlockpitCsv::shortenAddress) ?: Texts.NO_VALUE,
                    vote.count?.toString() ?: Texts.NO_VALUE,
                )
            }

        private fun utxoSource(transaction: BlockBookTransaction, address: String): BlockpitSource {
            val flow = BlockBookUtxoFlow.of(transaction, address)
            val remarks = buildList {
                if (flow.isOutgoing) add(BlockpitRemark(Assumed, Texts.UTXO_FLOW_REMARK))
                if (flow.isOutgoing && !flow.areAllInputsOwn) add(BlockpitRemark(Unclear, Texts.UTXO_SHARED_INPUTS))
            }

            return BlockpitSource(
                provider = BLOCKBOOK,
                structureLine = String.format(
                    Locale.ROOT,
                    Texts.UTXO_STRUCTURE_LINE,
                    flow.inputsCount,
                    flow.ownInputsCount,
                    flow.outputsCount,
                    flow.ownOutputsCount,
                ),
                hasMethods = false,
                extraLines = listOf(
                    String.format(
                        Locale.ROOT,
                        Texts.UTXO_FLOW_LINE,
                        BlockpitCsv.formatAmount(flow.ownIn),
                        BlockpitCsv.formatAmount(flow.ownOut),
                        flow.fee?.let(BlockpitCsv::formatAmount) ?: Texts.NO_VALUE,
                    ),
                ),
                remarks = remarks,
            )
        }
    }
}