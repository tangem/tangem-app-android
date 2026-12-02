package com.tangem.features.tangempay.withdraw.bank.preview.completion

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRoute
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.toFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.toRecipient
import com.tangem.features.tangempay.withdraw.bank.model.truncatedToCents
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.math.BigDecimal
import java.util.UUID

@Suppress("LongParameterList")
internal class RouteBankWithdrawCompletion @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val productInstanceId: String,
    @Assisted private val onDestinationChanged: (OfframpDestination) -> Unit,
    @Assisted private val onNetworkFeeChanged: (BigDecimal) -> Unit,
    @Assisted private val newRecipientListener: NewRecipientListener,
    private val bankOfframpOrderRepository: BankOfframpOrderRepository,
    private val bankWithdrawTransfer: BankWithdrawTransfer,
    private val attempts: BankWithdrawAttempts,
) : BankWithdrawCompletion {

    private var attempt: RouteAttempt? = null

    private var isTransferOutcomeUnknown = false

    private var isStoredIdempotencyKeyRefused = false

    private var isEarlierSendUnresolved = false

    private var outcomeToAcknowledge: List<BankWithdrawAttempt> = emptyList()

    override suspend fun acknowledgeOutcome() {
        bankWithdrawTransfer.acknowledge(userWalletId = userWalletId, shown = outcomeToAcknowledge)
        outcomeToAcknowledge = emptyList()
    }

    override suspend fun complete(draft: BankWithdrawDraft, onState: (CompletionState) -> Unit) {
        if (isTransferOutcomeUnknown) {
            onState(CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown))
            return
        }
        if (isEarlierSendUnresolved) {
            onState(CompletionState.WithdrawalInProgress)
            return
        }
        outcomeToAcknowledge = emptyList()
        val amount = draft.amount ?: return
        val token = draft.source?.token ?: return
        val destination = draft.destination ?: return
        val recipient = draft.toRecipient() ?: return
        onState(CompletionState.Sending)
        val created = createRoute(rail = destination.rail, recipient = recipient, onState = onState) ?: return
        val route = created.route
        if (route.fee.calculationType != FeeCalculationType.FIXED) {
            onNonFixedRouteFee(route = route, onState = onState)
            return
        }
        if (!route.matches(destination)) {
            onDestinationChanged(destination.copy(fee = route.fee, eta = route.eta))
            onState(CompletionState.Idle)
            return
        }
        transfer(
            request = BankWithdrawSendRequest(
                productInstanceId = productInstanceId,
                idempotencyKey = created.idempotencyKey,
                rail = destination.rail,
                isRecipientSaved = recipient is BankOfframpRecipient.Saved,
                bankAccountId = route.bankAccountId,
                depositAddress = route.depositAddress,
                amount = amount.truncatedToCents() + route.fee.amount,
                fee = route.fee.amount,
            ),
            maxNetworkFee = draft.networkFee,
            token = token,
            onState = onState,
        )
    }

    private suspend fun createRoute(
        rail: BankRail,
        recipient: BankOfframpRecipient,
        onState: (CompletionState) -> Unit,
    ): CreatedRoute? {
        val current = attempt?.takeIf { it.rail == rail && it.recipient == recipient }
            ?: RouteAttempt(rail = rail, recipient = recipient, idempotencyKey = idempotencyKeyFor(rail, recipient))
        attempt = current
        current.route?.let { return CreatedRoute(idempotencyKey = current.idempotencyKey, route = it) }
        return bankOfframpOrderRepository.createRoute(
            userWalletId = userWalletId,
            productInstanceId = productInstanceId,
            rail = current.rail,
            recipient = current.recipient,
            idempotencyKey = current.idempotencyKey,
        ).fold(
            ifLeft = { error ->
                if (current.recipient is BankOfframpRecipient.New && error.isRecipientRefusal()) {
                    newRecipientListener.onRejected(recipient = current.recipient.details, errorCode = error.errorCode)
                }
                onRouteFailed(error = error, onState = onState)
                null
            },
            ifRight = { route ->
                attempt = current.copy(route = route)
                if (current.recipient is BankOfframpRecipient.New) {
                    newRecipientListener.onSaved(current.recipient.details)
                }
                CreatedRoute(idempotencyKey = current.idempotencyKey, route = route)
            },
        )
    }

    private fun onRouteFailed(error: BankOfframpError, onState: (CompletionState) -> Unit) {
        TangemLogger.withTag(TAG).e("Bank withdraw route creation failed: $error")
        val isOutcomeUnknown = error is BankOfframpError.Unknown && error.isOutcomeUnknown
        if (!isOutcomeUnknown) {
            attempt = null
            isStoredIdempotencyKeyRefused = true
        }
        if (error == BankOfframpError.Validation) {
            onState(CompletionState.Idle)
        } else {
            onState(CompletionState.Failed(failure = error.toFailure(), errorCode = error.errorCode))
        }
    }

    private fun onNonFixedRouteFee(route: BankOfframpRoute, onState: (CompletionState) -> Unit) {
        TangemLogger.withTag(TAG).e("Bank withdraw route fee is not fixed: ${route.fee}")
        onState(CompletionState.Failed(PreviewFailure.General))
    }

    private suspend fun idempotencyKeyFor(rail: BankRail, recipient: BankOfframpRecipient): String {
        if (isStoredIdempotencyKeyRefused) return newIdempotencyKey()
        return attempts.findUnsettledIdempotencyKey(
            userWalletId = userWalletId,
            productInstanceId = productInstanceId,
            rail = rail,
            recipient = recipient,
        ) ?: newIdempotencyKey()
    }

    private suspend fun transfer(
        request: BankWithdrawSendRequest,
        maxNetworkFee: BigDecimal,
        token: CryptoCurrency.Token,
        onState: (CompletionState) -> Unit,
    ) {
        val result = bankWithdrawTransfer.send(
            userWalletId = userWalletId,
            token = token,
            request = request,
            maxNetworkFee = maxNetworkFee,
        )
        when (result) {
            is BankWithdrawSendResult.Sent -> {
                outcomeToAcknowledge = listOfNotNull(result.accepted)
                attempt = null
                onState(CompletionState.Completed)
            }
            BankWithdrawSendResult.Cancelled -> onState(CompletionState.Idle)
            BankWithdrawSendResult.NotSent -> onState(CompletionState.Failed(PreviewFailure.General))
            BankWithdrawSendResult.OutcomeUnknown -> {
                isTransferOutcomeUnknown = true
                onState(CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown))
            }
            is BankWithdrawSendResult.EarlierSendUnresolved -> {
                isEarlierSendUnresolved = true
                outcomeToAcknowledge = result.unseen
                onState(CompletionState.WithdrawalInProgress)
            }
            is BankWithdrawSendResult.NetworkFeeIncreased -> {
                onNetworkFeeChanged(result.networkFee)
                onState(CompletionState.Idle)
            }
        }
    }

    private fun newIdempotencyKey(): String = UUID.randomUUID().toString()

    private fun BankOfframpRoute.matches(destination: OfframpDestination): Boolean =
        fee.amount.compareTo(destination.fee.amount) == 0 &&
            fee.currency.equals(destination.fee.currency, ignoreCase = true) &&
            eta == destination.eta

    private data class RouteAttempt(
        val rail: BankRail,
        val recipient: BankOfframpRecipient,
        val idempotencyKey: String,
        val route: BankOfframpRoute? = null,
    )

    private class CreatedRoute(val idempotencyKey: String, val route: BankOfframpRoute)

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            productInstanceId: String,
            onDestinationChanged: (OfframpDestination) -> Unit,
            onNetworkFeeChanged: (BigDecimal) -> Unit,
            newRecipientListener: NewRecipientListener,
        ): RouteBankWithdrawCompletion
    }
}

private const val TAG = "RouteBankWithdrawCompletion"