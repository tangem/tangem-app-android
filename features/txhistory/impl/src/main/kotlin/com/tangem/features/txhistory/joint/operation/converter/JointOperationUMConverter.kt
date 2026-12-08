package com.tangem.features.txhistory.joint.operation.converter

import androidx.annotation.StringRes
import com.tangem.common.ui.components.currency.icon.converter.CryptoCurrencyToIconStateConverter
import com.tangem.common.ui.cosign.CosignRequestRowUM
import com.tangem.common.ui.cosign.SignatureProgressUM
import com.tangem.core.ui.components.transactions.state.TransactionItemUM
import com.tangem.core.ui.components.transactions.state.TxIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.format.bigdecimal.crypto
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.format
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_20
import com.tangem.core.ui.res.generated.icons.ic_chart_line_vertical_20
import com.tangem.core.ui.res.generated.icons.ic_copy_24
import com.tangem.core.ui.res.generated.icons.ic_cross_24
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.core.ui.res.generated.icons.ic_trash_bin_24
import com.tangem.core.ui.res.generated.icons.ic_user_plus_24
import com.tangem.domain.jointaccount.model.JointOperationSignerState.Answer
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.txhistory.converter.toCounterpartyUM
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM
import com.tangem.features.txhistory.impl.R
import com.tangem.features.txhistory.joint.operation.model.JointOperationFiat
import com.tangem.features.txhistory.joint.operation.model.JointOperationRecipient
import com.tangem.features.txhistory.joint.operation.model.JointOperationState
import com.tangem.features.txhistory.joint.operation.model.JointOperationState.Role
import com.tangem.features.txhistory.joint.operation.model.JointOperationState.YieldSwitch
import com.tangem.utils.StringsSigns
import com.tangem.utils.converter.Converter
import java.math.BigDecimal
import java.math.BigInteger
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import com.tangem.core.ui.R as CoreUiR

/** The operation laid out as the single-asset transaction details it becomes once sent */
internal class JointOperationUMConverter(
    private val currency: CryptoCurrency,
    private val onSignClick: () -> Unit,
    private val onSignersClick: () -> Unit,
    private val onCopyRecipientClick: () -> Unit,
    private val onCreateContactClick: () -> Unit,
    private val onRefuseClick: () -> Unit,
) : Converter<JointOperationUMConverter.Input, TxHistoryDetailsUM.SingleAsset> {

    private val iconStateConverter = CryptoCurrencyToIconStateConverter()

    override fun convert(value: Input): TxHistoryDetailsUM.SingleAsset {
        val state = value.state

        return TxHistoryDetailsUM.SingleAsset(
            header = header(
                state = state,
                menu = menu(
                    state = state,
                    canCreateContact = value.recipient?.canCreateContact == true,
                    canRefuse = !value.isRefusing,
                ),
            ),
            isBalanceHidden = value.isBalanceHidden,
            amountBlock = amountBlock(state = state, fiat = value.fiat),
            counterparty = value.recipient?.owner?.toCounterpartyUM(
                label = resourceReference(R.string.send_recipient),
                onCopyClick = onCopyRecipientClick,
            ),
            rows = listOfNotNull(feeRow(state)).toImmutableList(),
            cosign = cosignRow(state).takeUnless { state.isSending },
            cosignAction = if (state.isSending) {
                null
            } else {
                action(
                    state = state,
                    isSigning = value.isSigning,
                    isRefusing = value.isRefusing,
                    hasAnswered = value.hasAnswered,
                    isColdWallet = value.isColdWallet,
                )
            },
        )
    }

    /** Amber while signatures are collected; once sent it reads like any unconfirmed transaction */
    private fun header(
        state: JointOperationState,
        menu: ImmutableList<TxHistoryDetailsUM.MenuItemUM>,
    ): TxHistoryDetailsUM.HeaderUM {
        // A switch of Yield Mode is named the same while it collects signatures and once it is sent, as in the list
        val switchTitle = when (state.yieldSwitch) {
            YieldSwitch.ENABLE -> CoreUiR.string.transaction_history_enabling_yield_mode
            YieldSwitch.DISABLE -> CoreUiR.string.transaction_history_disabling_yield_mode
            null -> null
        }
        val icon = TxIcon.Vector(if (switchTitle == null) Icons.ic_arrow_up_20 else Icons.ic_chart_line_vertical_20)

        return if (state.isSending) {
            TxHistoryDetailsUM.HeaderUM(
                icon = icon,
                status = TransactionItemUM.Content.Status.Unconfirmed,
                title = resourceReference(switchTitle ?: CoreUiR.string.common_sending),
                subtitle = resourceReference(CoreUiR.string.joint_operation_sending_to_network),
                menu = menu,
            )
        } else {
            TxHistoryDetailsUM.HeaderUM(
                icon = icon,
                status = TransactionItemUM.Content.Status.Confirmed,
                title = resourceReference(switchTitle ?: CoreUiR.string.transaction_history_pending_send),
                subtitle = resourceReference(CoreUiR.string.transaction_history_awaiting_signatures),
                statusStyle = TxHistoryDetailsUM.HeaderUM.StatusStyle.Warning,
                menu = menu,
            )
        }
    }

    private fun cosignRow(state: JointOperationState) = CosignRequestRowUM(
        title = resourceReference(
            id = CoreUiR.string.joint_operation_signatures_progress,
            formatArgs = wrappedList(state.collected, state.threshold),
        ),
        progress = SignatureProgressUM(collected = state.collected, total = state.threshold),
        onClick = onSignersClick,
    )

    private fun menu(state: JointOperationState, canCreateContact: Boolean, canRefuse: Boolean) = buildList {
        if (state.recipient != null) {
            add(
                TxHistoryDetailsUM.MenuItemUM(
                    icon = Icons.ic_copy_24,
                    title = resourceReference(CoreUiR.string.common_copy_address),
                    action = TxHistoryDetailsUM.MenuItemUM.Action.Direct(onCopyRecipientClick),
                ),
            )
        }
        if (canCreateContact) {
            add(
                TxHistoryDetailsUM.MenuItemUM(
                    icon = Icons.ic_user_plus_24,
                    title = resourceReference(CoreUiR.string.address_book_add_contact),
                    action = TxHistoryDetailsUM.MenuItemUM.Action.Direct(onCreateContactClick),
                ),
            )
        }
        if (state.isSending || !state.canRefuse || !canRefuse) return@buildList
        val isInitiator = state.role == Role.INITIATOR
        add(
            TxHistoryDetailsUM.MenuItemUM(
                icon = if (isInitiator) Icons.ic_trash_bin_24 else Icons.ic_cross_24,
                title = resourceReference(
                    if (isInitiator) CoreUiR.string.common_cancel else CoreUiR.string.common_decline,
                ),
                isDestructive = true,
                action = TxHistoryDetailsUM.MenuItemUM.Action.Direct(onRefuseClick),
            ),
        )
    }.toImmutableList()

    private fun action(
        state: JointOperationState,
        isSigning: Boolean,
        isRefusing: Boolean,
        hasAnswered: Boolean,
        isColdWallet: Boolean,
    ): TxHistoryDetailsUM.CosignActionUM {
        // The model overlays a local answer into the state, so the answer alone says whether this member signed;
        // [hasAnswered] also covers a local decline and only blocks a second tap
        val hasSigned = state.ownAnswer == Answer.SIGNED || state.ownAnswer == Answer.CREATED
        val canSign = state.canSign && !hasAnswered && !isRefusing

        val isDeclined = state.ownAnswer == Answer.DECLINED
        val buttonText = when {
            isDeclined -> CoreUiR.string.joint_operation_declined
            hasSigned -> CoreUiR.string.joint_operation_signed
            else -> CoreUiR.string.common_sign
        }
        val caption = captionRes(state = state, isDeclined = isDeclined, hasSigned = hasSigned)

        return TxHistoryDetailsUM.CosignActionUM(
            buttonText = resourceReference(buttonText),
            caption = resourceReference(
                id = caption,
                formatArgs = wrappedList(state.threshold, state.membersCount),
            ),
            isEnabled = canSign,
            isLoading = isSigning || isRefusing,
            iconEnd = TangemIconUM.Icon(imageVector = Icons.ic_logo_tangem_20).takeIf { canSign && isColdWallet },
            isHoldToConfirm = canSign && !isColdWallet,
            onClick = onSignClick,
        )
    }

    @StringRes
    private fun captionRes(state: JointOperationState, isDeclined: Boolean, hasSigned: Boolean): Int = when {
        isDeclined -> CoreUiR.string.joint_operation_declined_footer
        // Signed or not, a switch of Yield Mode takes effect by itself once enough members approve it
        state.yieldSwitch == YieldSwitch.ENABLE -> CoreUiR.string.yield_module_joint_signatures_description
        state.yieldSwitch == YieldSwitch.DISABLE -> CoreUiR.string.yield_module_joint_signatures_disable_description
        hasSigned -> CoreUiR.string.joint_operation_signed_footer
        else -> CoreUiR.string.joint_operation_auto_sends_footer
    }

    private fun amountBlock(state: JointOperationState, fiat: JointOperationFiat): TxHistoryDetailsUM.AmountBlockUM {
        val asset = TxHistoryDetailsUM.AmountIconUM.Item.Currency(iconStateConverter.convert(currency))
        val provider = TxHistoryDetailsUM.AmountIconUM.Item.Resource(R.drawable.img_aave_22)
        val amountWei = state.amountWei

        return when (state.yieldSwitch) {
            // As in the history: the provider leads what it takes in and follows what it gives back
            YieldSwitch.ENABLE -> switchAmountBlock(
                icon = TxHistoryDetailsUM.AmountIconUM.OverlappingPair(leading = provider, trailing = asset),
                labelRes = CoreUiR.string.yield_module_transaction_to_supply,
                fiat = fiat,
            )
            YieldSwitch.DISABLE -> switchAmountBlock(
                icon = TxHistoryDetailsUM.AmountIconUM.OverlappingPair(leading = asset, trailing = provider),
                labelRes = CoreUiR.string.yield_module_transaction_to_return,
                fiat = fiat,
            )
            null -> {
                val amount = (amountWei ?: BigInteger.ZERO).toBigDecimal().movePointLeft(currency.decimals)
                TxHistoryDetailsUM.AmountBlockUM(
                    icon = TxHistoryDetailsUM.AmountIconUM.Single(iconStateConverter.convert(currency)),
                    amount = stringReference("${StringsSigns.MINUS} ${amount.formatted()}"),
                    fiatAmount = fiatAmountOf(amount = amount, fiat = fiat),
                    isFailed = false,
                )
            }
        }
    }

    /** The operation names no amount: the whole balance goes to the provider or comes back, so the balance is shown */
    private fun switchAmountBlock(
        icon: TxHistoryDetailsUM.AmountIconUM,
        @StringRes labelRes: Int,
        fiat: JointOperationFiat,
    ) = TxHistoryDetailsUM.AmountBlockUM(
        icon = icon,
        amount = stringReference(fiat.balance?.formatted() ?: StringsSigns.DASH_SIGN),
        label = resourceReference(labelRes),
        fiatAmount = fiat.balance?.let { balance -> fiatAmountOf(amount = balance, fiat = fiat) },
        isFailed = false,
    )

    private fun BigDecimal.formatted(): String {
        return format { crypto(cryptoCurrency = currency, ignoreSymbolPosition = true) }
    }

    /** A missing quote reaches the status as a zero rate, so zero means "unpriced", not "worth nothing" */
    private fun fiatAmountOf(amount: BigDecimal, fiat: JointOperationFiat): TextReference? {
        val rate = fiat.rate?.takeIf { it.signum() > 0 } ?: return null
        val formatted = (amount * rate).format {
            fiat(fiatCurrencyCode = fiat.appCurrency.code, fiatCurrencySymbol = fiat.appCurrency.symbol)
        }

        return stringReference(formatted)
    }

    /** The fee is the refund cap the Safe pays the relayer, the actual gas comes in lower, hence the tilde */
    private fun feeRow(state: JointOperationState): TxHistoryDetailsUM.InfoRowUM? {
        val feeCurrency = state.feeCurrency ?: return null
        val fee = state.feeAmount.toBigDecimal().movePointLeft(feeCurrency.decimals)
        val formatted = fee.format { crypto(cryptoCurrency = feeCurrency, ignoreSymbolPosition = true) }

        return TxHistoryDetailsUM.InfoRowUM(
            label = resourceReference(R.string.common_network_fee_title),
            value = stringReference("${StringsSigns.TILDE_SIGN}$formatted"),
            isValueHideable = true,
        )
    }

    data class Input(
        val state: JointOperationState,
        val isSigning: Boolean,
        val isRefusing: Boolean,
        val hasAnswered: Boolean,
        val recipient: JointOperationRecipient?,
        val isBalanceHidden: Boolean,
        val isColdWallet: Boolean,
        val fiat: JointOperationFiat,
    )
}