package com.tangem.features.txhistory.joint.operation.converter

import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.features.txhistory.converter.FiatConversion
import com.tangem.features.txhistory.converter.JointOperationTxToDetailsUMConverter
import com.tangem.features.txhistory.converter.recipientOrNull
import com.tangem.features.txhistory.entity.TxHistoryDetailsUM.MenuItemUM
import com.tangem.features.txhistory.joint.operation.model.JointOperationFiat
import com.tangem.features.txhistory.joint.operation.model.JointOperationRecipient
import com.tangem.features.txhistory.joint.operation.model.JointOperationSnapshot
import com.tangem.features.txhistory.joint.operation.model.JointOperationState
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions
import com.tangem.features.txhistory.joint.operation.model.JointOperationUserActions.Progress
import com.tangem.features.txhistory.joint.operation.signers.converter.JointOperationSignersUMConverter
import com.tangem.features.txhistory.joint.operation.signers.withCosign
import com.tangem.features.txhistory.joint.operation.ui.state.JointOperationUM
import com.tangem.features.txhistory.model.ResolvedOwner
import kotlinx.collections.immutable.ImmutableList

/**
 * What the sheet of a joint operation shows: an operation still collecting signatures with its actions, a finished
 * one as the card of the history.
 */
internal class JointOperationContentFactory(
    private val currency: CryptoCurrency,
    private val isColdWallet: Boolean,
    private val inFlightConverter: JointOperationUMConverter,
    private val finishedMenu: (JointOperationTx, JointOperationRecipient?) -> ImmutableList<MenuItemUM>,
    private val onCopyAddress: (String) -> Unit,
    private val onSignersClick: () -> Unit,
) {

    private val signersConverter = JointOperationSignersUMConverter()

    fun create(input: Input): JointOperationUM {
        if (input.actions.isGone) return JointOperationUM.Gone

        return when (val snapshot = input.snapshot) {
            JointOperationSnapshot.NotSynced -> JointOperationUM.Loading
            JointOperationSnapshot.Unreadable -> JointOperationUM.Gone
            is JointOperationSnapshot.InFlight -> inFlight(snapshot = snapshot, input = input)
            is JointOperationSnapshot.Finished -> finished(snapshot = snapshot, input = input)
        }
    }

    private fun inFlight(snapshot: JointOperationSnapshot.InFlight, input: Input): JointOperationUM {
        val actions = input.actions
        val state = snapshot.state.withOwnAnswer(answeredLocally = actions.answer)
        if (input.isRecipientAwaited(address = state.recipient)) return JointOperationUM.Loading

        return JointOperationUM.Content(
            operation = inFlightConverter.convert(
                value = JointOperationUMConverter.Input(
                    state = state,
                    isSigning = actions.progress == Progress.SIGNING,
                    isRefusing = actions.progress == Progress.REFUSING ||
                        isAwaitingCancellation(snapshot = snapshot, state = state, actions = actions),
                    hasAnswered = actions.answer != null,
                    recipient = input.recipient,
                    isBalanceHidden = input.isBalanceHidden,
                    isColdWallet = isColdWallet,
                    fiat = input.fiat,
                ),
            ),
            signers = signersConverter.convert(
                value = JointOperationSignersUMConverter.Input(
                    membersCount = state.membersCount,
                    signers = state.signers,
                    isVotingClosed = state.isVotingClosed,
                ),
            ),
        )
    }

    /** Nothing can be done to an operation on its way out: deleted here, held over a sync, or out of reach */
    private fun isAwaitingCancellation(
        snapshot: JointOperationSnapshot.InFlight,
        state: JointOperationState,
        actions: JointOperationUserActions,
    ): Boolean = actions.isDeleted || snapshot.isHeld || !state.isReachable && !state.isSending

    private fun finished(snapshot: JointOperationSnapshot.Finished, input: Input): JointOperationUM {
        val tx = snapshot.tx
        if (input.isRecipientAwaited(address = tx.recipientOrNull())) return JointOperationUM.Loading

        return JointOperationUM.Content(
            operation = finishedConverter(tx = tx, input = input)
                .convert(tx)
                .withCosign(
                    signatures = snapshot.signatures,
                    isCancelled = tx.operation.status == FinishedJointOperation.Status.CANCELLED,
                    onSignersClick = onSignersClick,
                ),
            signers = snapshot.signatures.signers,
        )
    }

    private fun finishedConverter(tx: JointOperationTx, input: Input) = JointOperationTxToDetailsUMConverter(
        currency = currency,
        onCopyAddress = onCopyAddress,
        menu = finishedMenu(tx, input.recipient),
        isBalanceHidden = input.isBalanceHidden,
        resolveRecipient = { address -> input.recipient?.owner ?: ResolvedOwner.External(address = address) },
        fiatConversion = FiatConversion(rate = input.fiat.rate, appCurrency = input.fiat.appCurrency),
    )

    /**
     * @property recipient the resolved owner of the address the operation sends to; `null` until it is resolved and
     * for an operation that sends nothing
     */
    data class Input(
        val snapshot: JointOperationSnapshot,
        val actions: JointOperationUserActions,
        val recipient: JointOperationRecipient?,
        val isBalanceHidden: Boolean,
        val fiat: JointOperationFiat,
    ) {

        /** An operation that switches Yield Mode names no [address], so it has no recipient to wait for */
        fun isRecipientAwaited(address: String?): Boolean = address != null && recipient == null
    }
}