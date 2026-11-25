package com.tangem.features.tangempay.withdraw.bank.preview.completion

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderRequest
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOrderResult
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpSignResult
import com.tangem.domain.tangempay.usecase.bankofframp.AwaitBankOfframpSignatureUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.CancelBankOfframpOrderUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.CreateBankOfframpOrderUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.SignBankOfframpOrderUseCase
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.preview.model.toFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.toOrderRequest
import com.tangem.utils.logging.TangemLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID

@Suppress("LongParameterList")
internal class OrderBankWithdrawCompletion @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val scope: CoroutineScope,
    @Assisted private val onOrderCreated: (BankOfframpOrderResult) -> Unit,
    private val createBankOfframpOrderUseCase: CreateBankOfframpOrderUseCase,
    private val awaitBankOfframpSignatureUseCase: AwaitBankOfframpSignatureUseCase,
    private val signBankOfframpOrderUseCase: SignBankOfframpOrderUseCase,
    private val cancelBankOfframpOrderUseCase: CancelBankOfframpOrderUseCase,
) : BankWithdrawCompletion {

    /**
     * Started on the first Send of a request, and its key is shared by every call of that attempt — creating the
     * order and signing it — so neither a retry nor a resubmitted signature can produce a second withdrawal. Dropped
     * once it can no longer be resumed: the transfer is signed, the order was abandoned, the backend refused the order,
     * or the draft now asks for something else. The next Send then starts a new attempt with a new key.
     */
    private var attempt: OrderAttempt? = null

    override suspend fun complete(draft: BankWithdrawDraft, onState: (CompletionState) -> Unit) {
        val request = draft.toOrderRequest() ?: return
        onState(CompletionState.Sending)
        val current = attemptFor(request)
        val orderId = current.resumableOrderId
        if (orderId == null) {
            createOrder(request = request, idempotencyKey = current.idempotencyKey, onState = onState)
        } else {
            awaitSignature(orderId = orderId, request = request, onState = onState)
        }
    }

    private suspend fun attemptFor(request: BankOfframpOrderRequest): OrderAttempt {
        val previous = attempt
        if (previous != null && previous.request == request) return previous
        previous?.resumableOrderId?.let { orderId -> scope.launch { cancelOrder(orderId = orderId) }.join() }
        return OrderAttempt(request = request, idempotencyKey = UUID.randomUUID().toString()).also { attempt = it }
    }

    private suspend fun createOrder(
        request: BankOfframpOrderRequest,
        idempotencyKey: String,
        onState: (CompletionState) -> Unit,
    ) {
        createBankOfframpOrderUseCase(
            userWalletId = userWalletId,
            request = request,
            idempotencyKey = idempotencyKey,
        ).fold(
            ifLeft = { error -> onOrderCreationFailed(error = error, onState = onState) },
            ifRight = { result -> onOrderPlaced(result = result, request = request, onState = onState) },
        )
    }

    private suspend fun onOrderPlaced(
        result: BankOfframpOrderResult,
        request: BankOfframpOrderRequest,
        onState: (CompletionState) -> Unit,
    ) {
        val bankAccountId = result.bankAccountId
        if (bankAccountId != null && !request.recipient.matchesBankAccount(bankAccountId)) {
            val cause = IllegalStateException("Order ${result.orderId} was placed for bank account $bankAccountId")
            onOrderFailed(error = BankOfframpError.Unknown(cause = cause), orderId = result.orderId, onState = onState)
            return
        }
        onOrderCreated(result)
        awaitSignature(orderId = result.orderId, request = request, onState = onState)
    }

    /** The backend prepares the transfer before it asks for a signature, so the order is polled until it does. */
    private suspend fun awaitSignature(
        orderId: String,
        request: BankOfframpOrderRequest,
        onState: (CompletionState) -> Unit,
    ) {
        attempt = attempt?.copy(resumableOrderId = null)
        awaitBankOfframpSignatureUseCase(userWalletId = userWalletId, orderId = orderId, request = request).fold(
            ifLeft = { error -> onOrderFailed(error = error, orderId = orderId, onState = onState) },
            ifRight = { payloadHash -> sign(orderId = orderId, payloadHash = payloadHash, onState = onState) },
        )
    }

    private suspend fun sign(orderId: String, payloadHash: String, onState: (CompletionState) -> Unit) {
        signBankOfframpOrderUseCase(
            userWalletId = userWalletId,
            orderId = orderId,
            payloadHash = payloadHash,
            idempotencyKey = requireNotNull(attempt?.idempotencyKey) {
                "Signing an order created without an idempotency key"
            },
        ).fold(
            ifLeft = { error -> onOrderFailed(error = error, orderId = orderId, onState = onState) },
            ifRight = { result ->
                when (result) {
                    BankOfframpSignResult.Signed -> onOrderSigned(onState)
                    BankOfframpSignResult.Cancelled -> onSignatureCancelled(orderId = orderId, onState = onState)
                }
            },
        )
    }

    private fun onOrderSigned(onState: (CompletionState) -> Unit) {
        attempt = null
        onState(CompletionState.Completed)
    }

    /** Aborting the card prompt abandons the transfer, so the order is cancelled and the summary becomes editable. */
    private suspend fun onSignatureCancelled(orderId: String, onState: (CompletionState) -> Unit) {
        attempt = null
        cancelOrder(orderId = orderId)
        onState(CompletionState.Idle)
    }

    private suspend fun cancelOrder(orderId: String) {
        cancelBankOfframpOrderUseCase(userWalletId = userWalletId, orderId = orderId).onLeft { error ->
            TangemLogger.withTag(TAG).e("Failed to cancel bank withdraw order $orderId: $error")
        }
    }

    private fun onOrderCreationFailed(error: BankOfframpError, onState: (CompletionState) -> Unit) {
        TangemLogger.withTag(TAG).e("Bank withdraw order creation failed: $error")
        if (error == BankOfframpError.WithdrawalInProgress) {
            attempt = null
            onState(CompletionState.WithdrawalInProgress)
            return
        }
        val isOutcomeUnknown = error is BankOfframpError.Unknown && error.isOutcomeUnknown
        if (!isOutcomeUnknown) attempt = null
        fail(error = error, resumableOrderId = null, onState = onState)
    }

    /**
     * The order already exists here: only a timeout leaves it usable, so only then may Retry resume it. Anything
     * else means the backend gave up on this order or the app refused it as not the one requested, and a retry has
     * to create a new one, so this one is cancelled — outside the send job, which a Retry would cancel with it —
     * before it can settle behind the user's back.
     */
    private fun onOrderFailed(error: BankOfframpError, orderId: String, onState: (CompletionState) -> Unit) {
        TangemLogger.withTag(TAG).e("Bank withdraw order $orderId failed: $error")
        val isResumable = error == BankOfframpError.PollingTimeout
        if (!isResumable) {
            attempt = null
            scope.launch { cancelOrder(orderId = orderId) }
        }
        fail(error = error, resumableOrderId = orderId.takeIf { isResumable }, onState = onState)
    }

    private fun fail(error: BankOfframpError, resumableOrderId: String?, onState: (CompletionState) -> Unit) {
        attempt = attempt?.copy(resumableOrderId = resumableOrderId)
        onState(CompletionState.Failed(error.toFailure()))
    }

    /** [resumableOrderId] is set when a failure left a live order behind, so Retry resumes it instead of a new one. */
    private data class OrderAttempt(
        val request: BankOfframpOrderRequest,
        val idempotencyKey: String,
        val resumableOrderId: String? = null,
    )

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            scope: CoroutineScope,
            onOrderCreated: (BankOfframpOrderResult) -> Unit,
        ): OrderBankWithdrawCompletion
    }
}

private const val TAG = "OrderBankWithdrawCompletion"