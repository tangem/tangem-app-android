package com.tangem.features.txhistory.converter

import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_chart_line_vertical_20
import com.tangem.core.ui.res.generated.icons.ic_document_20
import com.tangem.core.ui.res.generated.icons.ic_lightning_20
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.model.OnChainTx
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.model.ResolvedOwner
import com.tangem.utils.StringsSigns
import com.tangem.utils.converter.Converter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.math.BigInteger

/**
 * Details of a finished joint operation rendered from the operation: not on the loaded chain page, never sent to the
 * chain, or failed inside its relayer transaction — which still names the fee the Safe refunded.
 */
internal class JointOperationTxToDetailsUMConverter(
    private val currency: CryptoCurrency,
    private val onCopyAddress: (String) -> Unit,
    private val menu: ImmutableList<TxHistoryDetailsUM.MenuItemUM>,
    private val isBalanceHidden: Boolean,
    private val resolveRecipient: (String) -> ResolvedOwner,
    private val fiatConversion: FiatConversion,
) : Converter<JointOperationTx, TxHistoryDetailsUM.SingleAsset> {

    private val iconStateConverter = CryptoCurrencyToIconStateConverter()

    override fun convert(value: JointOperationTx): TxHistoryDetailsUM.SingleAsset = when (value) {
        is JointOperationTx.Transfer -> transfer(
            tx = value,
            recipient = value.transfer.intent.recipient,
            amountWei = value.transfer.intent.amountWei,
        )
        is JointOperationTx.Yield -> when (val intent = value.yield.intent) {
            is JointYieldIntent.Send -> transfer(tx = value, recipient = intent.recipient, amountWei = intent.amountWei)
            is JointYieldIntent.Enable,
            is JointYieldIntent.Disable,
            is JointYieldIntent.Approve,
            is JointYieldIntent.Withdraw,
            -> yieldSwitch(tx = value, intent = intent)
        }
    }

    private fun transfer(
        tx: JointOperationTx,
        recipient: String,
        amountWei: BigInteger,
    ): TxHistoryDetailsUM.SingleAsset {
        val status = tx.operation.status
        val cryptoAmount = amountWei.toBigDecimal().movePointLeft(currency.decimals)

        val amount = cryptoAmount.format { crypto(cryptoCurrency = currency, ignoreSymbolPosition = true) }
        val isExecuted = status == FinishedJointOperation.Status.EXECUTED

        return TxHistoryDetailsUM.SingleAsset(
            header = TxHistoryDetailsUM.HeaderUM(
                icon = TxIcon.Vector(Icons.ic_arrow_up_20),
                status = status.toUiStatus(),
                title = status.toTitle(),
                subtitle = headerSubtitle(tx.timestampMillis),
                menu = menu.withCopyAddress(recipient, onCopyAddress),
            ),
            isBalanceHidden = isBalanceHidden,
            amountBlock = TxHistoryDetailsUM.AmountBlockUM(
                icon = TxHistoryDetailsUM.AmountIconUM.Single(iconStateConverter.convert(currency)),
                amount = stringReference(
                    if (isExecuted) "${StringsSigns.MINUS_SIGN}${StringsSigns.THIN_SPACE}$amount" else amount,
                ),
                isFailed = !isExecuted,
                fiatAmount = fiatConversion.convert(cryptoAmount),
            ),
            counterparty = resolveRecipient(recipient).toCounterpartyUM(
                label = resourceReference(R.string.send_recipient),
                onCopyClick = { onCopyAddress(recipient) },
            ),
            rows = tx.feeRows(),
        )
    }

    /** An operation that turns Yield Mode on or off moves no funds itself, so the card has no amount and no recipient */
    private fun yieldSwitch(tx: JointOperationTx.Yield, intent: JointYieldIntent): TxHistoryDetailsUM.SingleAsset {
        val status = tx.operation.status.toUiStatus()

        return TxHistoryDetailsUM.SingleAsset(
            header = TxHistoryDetailsUM.HeaderUM(
                icon = intent.toIcon(),
                status = status,
                title = intent.toTitle(status),
                subtitle = headerSubtitle(tx.timestampMillis),
                menu = menu,
            ),
            isBalanceHidden = isBalanceHidden,
            amountBlock = null,
            counterparty = null,
            rows = tx.feeRows(),
        )
    }

    private fun JointOperationTx.feeRows(): ImmutableList<TxHistoryDetailsUM.InfoRowUM> {
        return (txInfo as? OnChainTx.BSDK)?.txInfo?.feeRows(currency) ?: persistentListOf()
    }

    /** The same names the chip of the operation carries in the history list */
    private fun JointYieldIntent.toTitle(status: TransactionItemUM.Content.Status): TextReference = when (this) {
        is JointYieldIntent.Enable -> if (status is TransactionItemUM.Content.Status.Failed) {
            resourceReference(R.string.transaction_history_yield_mode_not_enabled)
        } else {
            YieldEnterSpec.labels.resolve(status)
        }
        is JointYieldIntent.Disable -> YieldExitSpec.labels.resolve(status)
        is JointYieldIntent.Approve -> ApproveSpec.labels.resolve(status)
        is JointYieldIntent.Send,
        is JointYieldIntent.Withdraw,
        -> YieldWithdrawSpec.labels.resolve(status)
    }

    private fun JointYieldIntent.toIcon(): TxIcon = when (this) {
        is JointYieldIntent.Enable,
        is JointYieldIntent.Disable,
        -> TxIcon.Vector(Icons.ic_chart_line_vertical_20)
        is JointYieldIntent.Approve -> TxIcon.Vector(Icons.ic_document_20)
        is JointYieldIntent.Send,
        is JointYieldIntent.Withdraw,
        -> TxIcon.Vector(Icons.ic_lightning_20)
    }
}

/** Whom the operation sent funds to; `null` for one that only switches Yield Mode */
internal fun JointOperationTx.recipientOrNull(): String? = when (this) {
    is JointOperationTx.Transfer -> transfer.intent.recipient
    is JointOperationTx.Yield -> (yield.intent as? JointYieldIntent.Send)?.recipient
}