package com.tangem.data.txhistory.csv.blockpit

import com.tangem.data.txhistory.BuildConfig
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.models.EtherscanTransaction
import com.tangem.domain.txhistory.models.type.TxFeeType
import com.tangem.domain.txhistory.models.type.TxType
import java.util.Locale

/**
 * One transaction is one row, with two exceptions. One that moved several assets one way has a row for each asset, all
 * with the hash of the transaction, and the fee on the first one. One that has nothing to label has none: it moved no
 * asset into the columns and cost the address nothing, like a zero transfer in a transaction someone else signed, a
 * zero-value call received, or an outgoing token event nobody did for the address. The asset columns are filled from
 * what the type of the transaction names, and from the legs when it names nothing, see [BlockpitFacts]; the fee columns
 * from the fee type. The label follows the columns, see [BlockpitLabel], so what the transaction is goes to the comment, led
 * by its type, the way its fee was paid and whether a withdrawal from yield came with it.
 *
 * The comment is read from the top: the type, the fee, the yield withdrawal, the provider, how the provider's answer is
 * built, the method, the lines the provider adds, and the remarks. It is written for those who check the export, so a
 * production build leaves it empty; the column stays, it is a part of the Blockpit template.
 *
 * @param integrationName what the Integration Name column says for every row, see [BlockpitIntegrationName]
 * @param address the address of the account the rows are written for, the last column
 * @param isCommentEnabled whether the Comment column is filled
 * @param isWalletToken whether a contract is of a token of the wallet, see [BlockpitFacts]
 */
internal class BlockpitRowConverter(
    private val coin: CryptoCurrency.Coin,
    private val integrationName: String,
    private val address: String,
    private val remarks: BlockpitRemarks = BlockpitRemarks(),
    private val isCommentEnabled: Boolean = isCommentEnabledFor(BuildConfig.BUILD_TYPE),
    private val isWalletToken: (contract: String) -> Boolean = { true },
) {

    fun convert(
        tx: EtherscanTransaction,
        type: TxType,
        feeType: TxFeeType,
        source: BlockpitSource = BlockpitSource.etherscan(tx),
        symbolOf: (contract: String) -> String? = { null },
    ): List<BlockpitRow> = convert(
        info = BlockpitInfo.of(tx, coin, symbolOf),
        type = type,
        feeType = feeType,
        source = source,
    )

    fun convert(info: BlockpitInfo, type: TxType, feeType: TxFeeType, source: BlockpitSource): List<BlockpitRow> {
        val facts = BlockpitFacts(
            info = info,
            type = type,
            feeType = feeType,
            isWalletToken = isWalletToken,
        )

        return mainRows(facts, info, source) + listOfNotNull(yieldWithdrawalRow(facts, info, source))
    }

    private fun mainRows(facts: BlockpitFacts, info: BlockpitInfo, source: BlockpitSource): List<BlockpitRow> {
        val comment = if (isCommentEnabled) buildComment(facts, source) else ""

        return facts.rows.mapIndexed { index, columns ->
            mainRow(columns = columns, facts = facts.takeIf { index == 0 }, info = info, comment = comment)
        }
    }

    /** @param facts what the fee columns are read from, `null` for a row that does not have the fee */
    private fun mainRow(
        columns: BlockpitColumns,
        facts: BlockpitFacts?,
        info: BlockpitInfo,
        comment: String,
    ): BlockpitRow {
        val outgoing = columns.outgoing
        val incoming = columns.incoming

        return BlockpitRow(
            date = BlockpitCsv.formatDate(info.timestampMillis),
            integrationName = integrationName,
            label = columns.label.title,
            outgoingAsset = outgoing?.asset.orEmpty(),
            outgoingAmount = outgoing?.amount?.let(BlockpitCsv::formatAmount).orEmpty(),
            incomingAsset = incoming?.asset.orEmpty(),
            incomingAmount = incoming?.amount?.let(BlockpitCsv::formatAmount).orEmpty(),
            feeAsset = facts?.feeAsset.orEmpty(),
            feeAmount = facts?.feeAmount?.let(BlockpitCsv::formatAmount).orEmpty(),
            comment = comment,
            trxId = info.hash,
            address = address,
        )
    }

    /**
     * The withdrawal from the yield module that came with the type, as a `Deposit` of its own with the hash of the
     * transaction. The fee is on the main row, and the comment says that this row is the second one of the transaction.
     */
    private fun yieldWithdrawalRow(facts: BlockpitFacts, info: BlockpitInfo, source: BlockpitSource): BlockpitRow? {
        val withdrawn = facts.yieldWithdrawalAmount ?: return null

        return BlockpitRow(
            date = BlockpitCsv.formatDate(info.timestampMillis),
            integrationName = integrationName,
            label = BlockpitLabel.Deposit.title,
            outgoingAsset = "",
            outgoingAmount = "",
            incomingAsset = withdrawn.asset,
            incomingAmount = BlockpitCsv.formatAmount(withdrawn.amount),
            feeAsset = "",
            feeAmount = "",
            comment = if (isCommentEnabled) buildYieldWithdrawalComment(facts, source) else "",
            trxId = info.hash,
            address = address,
        )
    }

    private fun buildComment(facts: BlockpitFacts, source: BlockpitSource): String {
        val lines = listOfNotNull(
            BlockpitTypeLines.type(facts.type),
            BlockpitTypeLines.fee(facts.feeType),
            BlockpitTypeLines.yieldWithdrawal(facts.type, isRow = facts.yieldWithdrawalAmount != null),
            String.format(Locale.ROOT, BlockpitRemarkTexts.PROVIDER_LINE, source.provider),
            source.structureLine,
            methodLine(facts, source),
        ) + source.extraLines + (remarks.of(facts, source.provider) + source.remarks)
            .map { "${it.certainty.title}: ${it.text}" }

        return numbered(lines)
    }

    private fun buildYieldWithdrawalComment(facts: BlockpitFacts, source: BlockpitSource): String {
        val lines = listOfNotNull(
            BlockpitTypeLines.yieldWithdrawalRow(facts.type),
            BlockpitRemarkTexts.FEE_ON_MAIN_ROW,
            String.format(Locale.ROOT, BlockpitRemarkTexts.PROVIDER_LINE, source.provider),
            source.structureLine,
            methodLine(facts, source),
        ) + remarks.ofYieldWithdrawalRow().map { "${it.certainty.title}: ${it.text}" }

        return numbered(lines)
    }

    private fun numbered(lines: List<String>): String =
        lines.withIndex().joinToString(separator = "\n") { (index, line) -> "${index + 1}. $line" }

    private fun methodLine(facts: BlockpitFacts, source: BlockpitSource): String? {
        if (!source.hasMethods) return null
        val methodId = facts.methodId ?: return BlockpitRemarkTexts.NO_METHOD_LINE

        return String.format(
            Locale.ROOT,
            BlockpitRemarkTexts.METHOD_LINE,
            methodId,
            source.provider,
            facts.methodName ?: BlockpitRemarkTexts.NO_VALUE,
        )
    }

    companion object {

        private val COMMENTED_BUILD_TYPES = setOf("debug", "internal")

        fun isCommentEnabledFor(buildType: String): Boolean = buildType in COMMENTED_BUILD_TYPES
    }
}