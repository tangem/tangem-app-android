package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpQuote
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpTransfer
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawCharge
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.chargesLike
import com.tangem.features.tangempay.withdraw.bank.model.isPricedAt
import com.tangem.features.tangempay.withdraw.bank.model.scheduledCharge
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.isLockTrusted
import com.tangem.features.tangempay.withdraw.bank.preview.model.toFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.toRecipient
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.math.BigDecimal
import java.util.UUID

@Suppress("LongParameterList")
internal class SpeiBankWithdrawCompletion @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val productInstanceId: String,
    @Assisted private val onDestinationChanged: (OfframpDestination) -> Unit,
    @Assisted private val onNetworkFeeChanged: (BigDecimal) -> Unit,
    @Assisted private val onQuoteExpired: () -> Unit,
    @Assisted private val newRecipientListener: NewRecipientListener,
    @Assisted private val onTransferSent: (BankOfframpTransfer) -> Unit,
    private val bankOfframpOrderRepository: BankOfframpOrderRepository,
    private val bankWithdrawTransfer: BankWithdrawTransfer,
    private val currentTimeProvider: CurrentTimeProvider,
) : BankWithdrawCompletion {

    override val quote: StateFlow<BankOfframpQuote?>
        field = MutableStateFlow<BankOfframpQuote?>(null)

    private var attempt: QuoteAttempt? = null

    private val registeredRecipients = mutableMapOf<BankOfframpRecipient, BankOfframpRecipient.Saved>()

    private var isTransferOutcomeUnknown = false

    private var isEarlierSendUnresolved = false

    private var outcomeToAcknowledge: List<BankWithdrawAttempt> = emptyList()

    override suspend fun prepare(draft: BankWithdrawDraft, onState: (CompletionState) -> Unit) {
        val request = draft.toQuoteRequest() ?: return
        if (sendableQuoteFor(request) == null) refreshQuote(request = request, onState = onState)
    }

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
        val request = draft.toQuoteRequest() ?: return
        val token = draft.source?.token ?: return
        val quote = sendableQuoteFor(request)
        if (quote == null) {
            refreshQuote(request = request, onState = onState)
            return
        }
        onState(CompletionState.Sending)
        bankOfframpOrderRepository.createTransfer(userWalletId = userWalletId, quoteId = quote.quoteId).fold(
            ifLeft = { error -> onTransferRequestFailed(error = error, request = request, onState = onState) },
            ifRight = { transfer ->
                if (transfer.matches(quote)) {
                    send(transfer = transfer, quote = quote, draft = draft, token = token, onState = onState)
                } else {
                    onTransferMismatch(transfer = transfer, quote = quote, onState = onState)
                }
            },
        )
    }

    private fun onTransferMismatch(
        transfer: BankOfframpTransfer,
        quote: BankOfframpQuote,
        onState: (CompletionState) -> Unit,
    ) {
        TangemLogger.withTag(TAG).e(
            "SPEI transfer ${transfer.transferId} pays ${transfer.destinationAmount} for ${transfer.sourceAmount}, " +
                "quote ${quote.quoteId} ${quote.destinationAmount} for ${quote.sourceAmount}; nothing sent",
        )
        attempt = null
        onState(CompletionState.Failed(PreviewFailure.General))
    }

    private fun sendableQuoteFor(request: QuoteRequest): BankOfframpQuote? {
        val current = attempt?.takeIf { it.request == request } ?: return null
        return current.quote?.takeIf {
            !current.isLockTrusted || currentTimeProvider.nowMillis() < it.sendDeadline.millis
        }
    }

    /**
     * A quote request the backend never answered (offline, 5xx) keeps the terms loading and is asked again after a
     * growing pause, under the same key, for about two minutes. A refusal, an expired session or a longer silence shows
     * its failure, since the same code also covers failures that never recover.
     */
    private suspend fun refreshQuote(
        request: QuoteRequest,
        onState: (CompletionState) -> Unit,
        isTariffAdopted: Boolean = false,
    ) {
        onState(CompletionState.Idle)
        var retryDelayMillis = FIRST_RETRY_DELAY_MILLIS
        var attemptsLeft = MAX_UNANSWERED_QUOTE_ATTEMPTS
        while (true) {
            val error = when (val result = requestQuote(request)) {
                is Either.Left -> result.value
                is Either.Right -> {
                    onQuoteReceived(
                        request = request,
                        newQuote = result.value,
                        isTariffAdopted = isTariffAdopted,
                        onState = onState,
                    )
                    return
                }
            }
            attemptsLeft--
            if (!error.isUnanswered() || attemptsLeft == 0) {
                onQuoteFailed(error = error, request = request, onState = onState)
                return
            }
            val message = "SPEI quote failed, retrying in $retryDelayMillis ms: $error"
            // Only the first miss goes to the exported log; an outage would otherwise add a line every 30 s.
            if (retryDelayMillis == FIRST_RETRY_DELAY_MILLIS) {
                TangemLogger.withTag(TAG).e(message)
            } else {
                TangemLogger.withTag(TAG).d(message)
            }
            delay(retryDelayMillis)
            retryDelayMillis = (retryDelayMillis * 2).coerceAtMost(MAX_RETRY_DELAY_MILLIS)
        }
    }

    private suspend fun requestQuote(request: QuoteRequest): Either<BankOfframpError, BankOfframpQuote> {
        val current = attempt?.takeIf { it.request == request && it.quote == null }
            ?: QuoteAttempt(request = request, idempotencyKey = UUID.randomUUID().toString())
        attempt = current
        quote.value = null
        return either {
            val newQuote = bankOfframpOrderRepository.createQuote(
                userWalletId = userWalletId,
                productInstanceId = productInstanceId,
                amount = request.charge.sourceAmount,
                recipient = registeredRecipients[request.recipient] ?: request.recipient,
                idempotencyKey = current.idempotencyKey,
            ).bind()
            request.recipient.unregisteredNew()?.let { recipient ->
                registeredRecipients[recipient] = BankOfframpRecipient.Saved(newQuote.bankAccountId)
                newRecipientListener.onSaved(recipient.details)
            }
            ensure(newQuote.isPricedAt(request.charge.sourceAmount)) {
                val tariffFee = newQuote.fee.amountFor(newQuote.sourceAmount)
                quoteRefusal(
                    "SPEI quote ${newQuote.quoteId} locks ${newQuote.sourceAmount} for a fee of " +
                        "${newQuote.feeAmount} where its tariff charges $tariffFee; " +
                        "${request.charge.sourceAmount} was asked",
                )
            }
            newQuote
        }
            .onLeft { error -> if (!error.isOutcomeUnknown()) attempt = null }
    }

    private suspend fun onQuoteReceived(
        request: QuoteRequest,
        newQuote: BankOfframpQuote,
        isTariffAdopted: Boolean,
        onState: (CompletionState) -> Unit,
    ) {
        when {
            newQuote.fee.chargesLike(request.charge.fee) -> hold(request = request, newQuote = newQuote)
            isTariffAdopted -> {
                attempt = null
                val refusal = quoteRefusal(
                    "SPEI quote ${newQuote.quoteId} charges ${newQuote.fee} after ${request.charge.fee} was adopted",
                )
                onQuoteFailed(error = refusal, request = request, onState = onState)
            }
            else -> {
                TangemLogger.withTag(TAG).i(
                    "SPEI quote ${newQuote.quoteId} charges ${newQuote.fee}, not ${request.charge.fee}; requoting",
                )
                attempt = null
                val repriced = request.repricedAt(newQuote)
                onDestinationChanged(repriced.destination)
                refreshQuote(request = repriced, onState = onState, isTariffAdopted = true)
            }
        }
    }

    private fun hold(request: QuoteRequest, newQuote: BankOfframpQuote) {
        val current = attempt?.takeIf { it.request == request } ?: return
        attempt = current.copy(
            quote = newQuote,
            isLockTrusted = newQuote.isLockTrusted(currentTimeProvider.nowMillis()),
        )
        quote.value = newQuote
    }

    private fun quoteRefusal(message: String): BankOfframpError =
        BankOfframpError.Unknown(cause = IllegalStateException(message))

    private suspend fun onTransferRequestFailed(
        error: BankOfframpError,
        request: QuoteRequest,
        onState: (CompletionState) -> Unit,
    ) {
        TangemLogger.withTag(TAG).e("SPEI transfer creation failed: $error")
        if (error == BankOfframpError.QuoteExpired) {
            onQuoteExpired()
            attempt = null
            refreshQuote(request = request, onState = onState)
            return
        }
        if (!error.isOutcomeUnknown()) attempt = null
        onState(CompletionState.Failed(failure = error.toFailure(), errorCode = error.errorCode))
    }

    private fun onQuoteFailed(error: BankOfframpError, request: QuoteRequest, onState: (CompletionState) -> Unit) {
        TangemLogger.withTag(TAG).e("SPEI quote failed: $error")
        val unregistered = request.recipient.unregisteredNew()
        if (unregistered != null && error.isRecipientRefusal()) {
            newRecipientListener.onRejected(recipient = unregistered.details, errorCode = error.errorCode)
        }
        onState(
            CompletionState.Failed(failure = error.toFailure(), errorCode = error.errorCode, isQuoteFailure = true),
        )
    }

    private suspend fun send(
        transfer: BankOfframpTransfer,
        quote: BankOfframpQuote,
        draft: BankWithdrawDraft,
        token: CryptoCurrency.Token,
        onState: (CompletionState) -> Unit,
    ) {
        val result = bankWithdrawTransfer.send(
            userWalletId = userWalletId,
            token = token,
            request = BankWithdrawSendRequest(
                productInstanceId = productInstanceId,
                idempotencyKey = quote.quoteId,
                rail = BankRail.SPEI,
                isRecipientSaved = draft.toRecipient() is BankOfframpRecipient.Saved,
                bankAccountId = quote.bankAccountId,
                depositAddress = transfer.depositAddress,
                amount = transfer.sourceAmount,
                fee = quote.feeAmount ?: BigDecimal.ZERO,
            ),
            maxNetworkFee = draft.networkFee,
        )
        when (result) {
            is BankWithdrawSendResult.Sent -> {
                outcomeToAcknowledge = listOfNotNull(result.accepted)
                attempt = null
                onTransferSent(transfer)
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

    private fun BankWithdrawDraft.toQuoteRequest(): QuoteRequest? {
        val charge = scheduledCharge() ?: return null
        val destination = destination ?: return null
        val recipient = toRecipient() ?: return null
        return QuoteRequest(amount = charge.amount, destination = destination, recipient = recipient)
    }

    private fun BankOfframpRecipient.unregisteredNew(): BankOfframpRecipient.New? =
        (this as? BankOfframpRecipient.New)?.takeIf { it !in registeredRecipients }

    private fun BankOfframpError.isOutcomeUnknown(): Boolean = this is BankOfframpError.Unknown && isOutcomeUnknown

    private fun BankOfframpError.isUnanswered(): Boolean =
        this is BankOfframpError.Unknown && errorCode in UNANSWERED_ERROR_CODES

    private fun BankOfframpTransfer.matches(quote: BankOfframpQuote): Boolean =
        sourceAmount.compareTo(quote.sourceAmount) == 0 && destinationAmount.compareTo(quote.destinationAmount) == 0

    private data class QuoteRequest(
        val amount: BigDecimal,
        val destination: OfframpDestination,
        val recipient: BankOfframpRecipient,
    ) {
        val charge = BankWithdrawCharge.Scheduled(amount = amount, fee = destination.fee)

        fun repricedAt(quote: BankOfframpQuote): QuoteRequest =
            copy(destination = destination.copy(fee = quote.fee, eta = quote.eta))
    }

    private data class QuoteAttempt(
        val request: QuoteRequest,
        val idempotencyKey: String,
        val quote: BankOfframpQuote? = null,
        val isLockTrusted: Boolean = true,
    )

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            productInstanceId: String,
            onDestinationChanged: (OfframpDestination) -> Unit,
            onNetworkFeeChanged: (BigDecimal) -> Unit,
            onQuoteExpired: () -> Unit,
            newRecipientListener: NewRecipientListener,
            onTransferSent: (BankOfframpTransfer) -> Unit,
        ): SpeiBankWithdrawCompletion
    }
}

private const val TAG = "SpeiBankWithdrawCompletion"
private const val FIRST_RETRY_DELAY_MILLIS = 2_000L
private const val MAX_RETRY_DELAY_MILLIS = 30_000L
private const val MAX_UNANSWERED_QUOTE_ATTEMPTS = 8
private val UNANSWERED_ERROR_CODES = setOf(
    TangemPayApiError.UnknownWithoutCode.errorCode,
    TangemPayApiError.ServerUnavailable.errorCode,
)