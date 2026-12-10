package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.either
import com.tangem.blockchainsdk.utils.toBlockchain
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckResult
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents.RecipientCheckScreen
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.model.bankofframp.MoonpayOfframpOrderState
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.toMoonpayOfframpState
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawEntry
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawCharge
import com.tangem.features.tangempay.withdraw.bank.model.BankWithdrawDraft
import com.tangem.features.tangempay.withdraw.bank.model.recipientDetails
import com.tangem.features.tangempay.withdraw.bank.model.scheduledCharge
import com.tangem.features.tangempay.withdraw.bank.preview.model.PreviewFailure
import com.tangem.features.tangempay.withdraw.bank.preview.model.toRecipient
import com.tangem.features.tangempay.withdraw.toFullName
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Suppress("LongParameterList")
internal class MoonpayBankWithdrawCompletion @AssistedInject constructor(
    @Assisted private val userWalletId: UserWalletId,
    @Assisted private val productInstanceId: String,
    @Assisted onNetworkFeeChanged: (BigDecimal) -> Unit,
    @Assisted private val newRecipientListener: NewRecipientListener,
    startOrderUseCase: StartOrderUseCase,
    orderPoller: OrderPoller,
    private val orders: MoonpayWithdrawOrders,
    bankWithdrawTransfer: BankWithdrawTransfer,
    private val currentTimeProvider: CurrentTimeProvider,
    private val recipientCheckAnalytics: RecipientCheckAnalyticsSender,
) : BankWithdrawCompletion {

    private var attempt: OrderAttempt? = null

    private var blockingOrder: ActiveMoonpayOrder? = null

    private var isResumedOrderTaken = false

    private val payment = MoonpayOrderPayment(
        userWalletId = userWalletId,
        onNetworkFeeChanged = onNetworkFeeChanged,
        orders = orders,
        bankWithdrawTransfer = bankWithdrawTransfer,
    )

    private val orderWatch = MoonpayOrderWatch(userWalletId, startOrderUseCase, orderPoller)

    private val cancellation = MoonpayOrderCancellation(userWalletId, orderWatch, orders)

    override fun initialState(draft: BankWithdrawDraft): CompletionState {
        val request = draft.toPayoutRequest() ?: return CompletionState.Idle
        return if (readyOrderFor(request) == null) CompletionState.CheckingRecipient else CompletionState.Idle
    }

    override suspend fun prepare(draft: BankWithdrawDraft, onState: (CompletionState) -> Unit) {
        val request = draft.toPayoutRequest() ?: return
        when {
            cancellation.takeRejected(request.rejectedOrderId) -> {
                onState(CompletionState.Failed(PreviewFailure.RecipientRejected))
            }
            readyOrderFor(request) == null -> checkRecipient(request = request, onState = onState)
            else -> keepDraftCurrent(request)
        }
    }

    override suspend fun complete(draft: BankWithdrawDraft, onState: (CompletionState) -> Unit) {
        payment.begin()?.let { refusal ->
            onState(refusal)
            return
        }
        val request = draft.toPayoutRequest() ?: return
        val issuedOrder = readyOrderFor(request)
        if (issuedOrder == null) {
            checkRecipient(request = request, onState = onState)
            return
        }
        val order = rereadReadyOrder(orderId = issuedOrder.id)
        if (order == null) {
            onState(CompletionState.Failed(PreviewFailure.General))
            return
        }
        if (!order.isPayableWith(request.token)) {
            logger.e("MoonPay payout order ${order.id} gave ${order.depositAddress}, not an address of its network")
            onState(CompletionState.Failed(PreviewFailure.UnpayableOrder))
            return
        }
        val bankAccountId = order.bankAccountId ?: request.savedBankAccountId
        if (bankAccountId == null) {
            logger.e("MoonPay payout order ${order.id} awaits a transfer without a bank account, nothing is sent")
            onState(CompletionState.Failed(PreviewFailure.General))
            return
        }
        onState(CompletionState.Sending)
        transfer(order = order, bankAccountId = bankAccountId, request = request, onState = onState)
    }

    override suspend fun acknowledgeOutcome() {
        payment.acknowledgeOutcome()
    }

    override suspend fun cancelOrder(): Boolean {
        val orderId = attempt?.orderId ?: blockingOrder?.orderId ?: return cancellation.discardRejected()
        return cancellation.cancel(orderId = orderId, isAddressIssued = isAddressIssued(orderId)).also { isCanceled ->
            if (isCanceled) {
                attempt = null
                blockingOrder = null
            }
        }
    }

    private fun isAddressIssued(orderId: String): Boolean =
        attempt?.ready?.id == orderId || blockingOrder?.takeIf { it.isAwaitingTransfer }?.orderId == orderId

    private fun readyOrderFor(request: PayoutRequest): ReadyOrder? =
        attempt?.takeIf { it.recipient == request.recipient }?.ready

    private suspend fun rereadReadyOrder(orderId: String): ReadyOrder? {
        val order = orders.readOrder(userWalletId = userWalletId, orderId = orderId).getOrNull() ?: return null
        val outcome = order.toCheckOutcome()
        if (outcome is CheckOutcome.Ready) {
            attempt = attempt?.copy(ready = outcome.order)
            return outcome.order
        }
        logger.e("MoonPay payout order $orderId no longer awaits the transfer, nothing is sent")
        if (outcome != null) {
            attempt = null
            orders.discardDraft(userWalletId = userWalletId, orderId = orderId)
        }
        return null
    }

    private suspend fun checkRecipient(request: PayoutRequest, onState: (CompletionState) -> Unit) {
        onState(CompletionState.CheckingRecipient)
        cancelOrderOfOtherRecipient(request.recipient)
        val current = attempt ?: request.newAttempt(resumedOrderId = takeResumedOrderId(request))
        attempt = current
        val launch = current.orderId?.let { orderId ->
            OrderLaunch.Track(orderId = orderId, status = TangemPayOrder.Status.PROCESSING)
        } ?: OrderLaunch.Create(
            request = CustomerOrderRequest.BankOfframpMoonpay(
                productInstanceId = productInstanceId,
                recipient = request.recipient,
            ),
            idempotencyKey = current.idempotencyKey,
        )
        var isOrderAccepted = current.withdrawDraft != null
        val outcome = orderWatch.await(launch = launch, timeout = RECIPIENT_CHECK_WAIT) { pollingState ->
            val order = (pollingState as? OrderPollingState.Loaded)?.order
            when {
                order != null && !order.isFor(request, productInstanceId) -> CheckOutcome.Foreign(order.id)
                order != null && !isOrderAccepted -> {
                    isOrderAccepted = true
                    acceptOrder(orderId = order.id, request = request) ?: pollingState.toCheckOutcome()
                }
                else -> pollingState.toCheckOutcome()
            }
        }.getOrElse { error ->
            onOrderFailed(error = error, request = request, onState = onState)
            return
        }
        onCheckOutcome(outcome = outcome, request = request, onState = onState)
    }

    private fun takeResumedOrderId(request: PayoutRequest): String? =
        request.resumedOrderId?.takeUnless { isResumedOrderTaken }?.also { isResumedOrderTaken = true }

    private suspend fun cancelOrderOfOtherRecipient(recipient: BankOfframpRecipient) {
        val previous = attempt?.takeIf { it.recipient != recipient } ?: return
        attempt = null
        val orderId = previous.orderId ?: return
        logger.i("Recipient changed, MoonPay payout order $orderId is canceled")
        orders.cancel(userWalletId = userWalletId, orderId = orderId)
    }

    private suspend fun acceptOrder(orderId: String, request: PayoutRequest): CheckOutcome? {
        val stored = orders.findDraft(userWalletId = userWalletId, orderId = orderId)
        if (stored?.isTransferSigned == true) {
            logger.e("MoonPay payout order $orderId came back after its transfer was signed, reporting it again")
            orders.reportTransferSent(userWalletId = userWalletId, draft = stored)
            return CheckOutcome.AlreadyPaid
        }
        logger.i("MoonPay payout order $orderId accepted")
        val withdrawDraft = stored?.withChargeOf(request) ?: request.toWithdrawDraft(orderId)
        attempt = attempt?.copy(orderId = orderId, withdrawDraft = withdrawDraft)
        orders.saveDraft(userWalletId = userWalletId, draft = withdrawDraft)
        cancellation.discardRejected()
        return null
    }

    private suspend fun onOrderFailed(
        error: TangemPayApiError,
        request: PayoutRequest,
        onState: (CompletionState) -> Unit,
    ) {
        logger.e("MoonPay payout order not created: $error")
        if (!error.isOutcomeUnknown()) attempt = null
        when (error) {
            TangemPayApiError.BankOfframpActiveOrderExists -> onActiveOrderExists(request, onState)
            TangemPayApiError.BankOfframpInvalidBankAccount -> {
                request.newRecipientDetails?.let { newRecipientListener.onRejected(it, errorCode = error.errorCode) }
                onState(CompletionState.Failed(PreviewFailure.RecipientRejected, errorCode = error.errorCode))
            }
            TangemPayApiError.BankOfframpSepaPayoutDisabled -> onState(
                CompletionState.Failed(PreviewFailure.UnsupportedConfiguration, errorCode = error.errorCode),
            )
            else -> onState(CompletionState.Failed(PreviewFailure.General, errorCode = error.errorCode))
        }
    }

    private suspend fun onActiveOrderExists(request: PayoutRequest, onState: (CompletionState) -> Unit) {
        val active = orders.findActiveOrder(userWalletId = userWalletId, productInstanceId = productInstanceId)
            .getOrNull()
        val signedDraft = active?.draft?.takeIf(MoonpayWithdrawDraft::isTransferSigned)
        when {
            active == null -> onState(CompletionState.WithdrawalInProgress)
            signedDraft != null -> {
                logger.e("MoonPay payout order ${active.orderId} blocks a new one after its transfer was signed")
                orders.reportTransferSent(userWalletId = userWalletId, draft = signedDraft)
                onState(CompletionState.WithdrawalInProgress)
            }
            active.orderId == request.resumedOrderId -> {
                logger.i("MoonPay payout order ${active.orderId} is the resumed one, it is tracked again")
                attempt = request.newAttempt(resumedOrderId = active.orderId)
                checkRecipient(request = request, onState = onState)
            }
            else -> {
                logger.i("MoonPay payout order ${active.orderId} blocks a new one")
                blockingOrder = active
                onState(CompletionState.ActiveOrderFound(active))
            }
        }
    }

    private suspend fun onCheckOutcome(
        outcome: CheckOutcome?,
        request: PayoutRequest,
        onState: (CompletionState) -> Unit,
    ) {
        val current = attempt ?: return
        when (outcome) {
            is CheckOutcome.Foreign -> {
                logger.e("MoonPay payout order ${outcome.orderId} is not for this account or recipient, left as it is")
                attempt = null
                onState(CompletionState.WithdrawalInProgress)
            }
            CheckOutcome.AlreadyPaid -> {
                attempt = null
                onState(CompletionState.WithdrawalInProgress)
            }
            null -> {
                logger.i("MoonPay payout order ${current.orderId} still checks the recipient, the check goes on")
                onState(CompletionState.RecipientCheckContinues)
            }
            is CheckOutcome.Ready -> {
                logger.i("MoonPay payout order ${outcome.order.id} awaits the transfer")
                recipientCheckAnalytics.sendCheckFinished(
                    attempt = current,
                    orderId = outcome.order.id,
                    orderCreatedAtMillis = outcome.order.createdAtMillis,
                    result = RecipientCheckResult.READY,
                    request = request,
                )
                attempt = current.copy(ready = outcome.order)
                request.newRecipientDetails?.let(newRecipientListener::onSaved)
                onState(CompletionState.Idle)
            }
            is CheckOutcome.Rejected -> {
                logger.e("MoonPay payout order ${outcome.orderId} refused the recipient")
                recipientCheckAnalytics.sendCheckFinished(
                    attempt = current,
                    orderId = outcome.orderId,
                    orderCreatedAtMillis = outcome.createdAtMillis,
                    result = RecipientCheckResult.REFUSED,
                    request = request,
                )
                attempt = null
                cancellation.rejectedOrderId = outcome.orderId
                request.newRecipientDetails?.let { newRecipientListener.onRejected(it, errorCode = null) }
                onState(CompletionState.Failed(PreviewFailure.RecipientRejected))
            }
            CheckOutcome.Lost -> {
                logger.e("MoonPay payout order ${current.orderId} ended before the transfer")
                attempt = null
                current.orderId?.let { orders.discardDraft(userWalletId = userWalletId, orderId = it) }
                onState(CompletionState.Failed(PreviewFailure.General))
            }
        }
    }

    private suspend fun keepDraftCurrent(request: PayoutRequest) {
        val current = attempt ?: return
        val stored = current.withdrawDraft ?: return
        val updated = stored.withChargeOf(request)
        if (updated == stored) return
        attempt = current.copy(withdrawDraft = updated)
        orders.saveDraft(userWalletId = userWalletId, draft = updated)
    }

    private suspend fun transfer(
        order: ReadyOrder,
        bankAccountId: String,
        request: PayoutRequest,
        onState: (CompletionState) -> Unit,
    ) {
        val current = attempt ?: return
        payment.pay(
            transfer = MoonpayTransfer(
                token = request.token,
                request = BankWithdrawSendRequest(
                    productInstanceId = productInstanceId,
                    idempotencyKey = current.idempotencyKey,
                    rail = request.destination.rail,
                    isRecipientSaved = request.recipient is BankOfframpRecipient.Saved,
                    bankAccountId = bankAccountId,
                    depositAddress = order.depositAddress,
                    amount = request.charge.sourceAmount,
                    fee = request.charge.railFee,
                ),
                maxNetworkFee = request.networkFee,
                confirmedDraft = (current.withdrawDraft ?: request.toWithdrawDraft(order.id)).withChargeOf(request),
            ),
            onOrderSpent = { attempt = null },
            onState = onState,
        )
    }

    private fun PayoutRequest.toWithdrawDraft(orderId: String) = newWithdrawDraft(
        orderId = orderId,
        productInstanceId = productInstanceId,
        createdAtMillis = currentTimeProvider.nowMillis(),
        transferReportKey = newKey(),
    )

    @AssistedFactory
    interface Factory {
        fun create(
            userWalletId: UserWalletId,
            productInstanceId: String,
            onNetworkFeeChanged: (BigDecimal) -> Unit,
            newRecipientListener: NewRecipientListener,
        ): MoonpayBankWithdrawCompletion
    }

    private companion object {
        val logger = TangemLogger.withTag("MoonpayBankWithdrawCompletion")
        val RECIPIENT_CHECK_WAIT = 30.seconds
    }
}

/**
 * Pays an order whose recipient passed the check, and refuses the next payment while an earlier send is unresolved
 * or its outcome unknown.
 */
private class MoonpayOrderPayment(
    private val userWalletId: UserWalletId,
    private val onNetworkFeeChanged: (BigDecimal) -> Unit,
    private val orders: MoonpayWithdrawOrders,
    private val bankWithdrawTransfer: BankWithdrawTransfer,
) {

    private var isTransferOutcomeUnknown = false

    private var isEarlierSendUnresolved = false

    private var outcomeToAcknowledge: List<BankWithdrawAttempt> = emptyList()

    /** The state a new payment is refused with; without one, the last outcome is no longer to acknowledge. */
    fun begin(): CompletionState? {
        if (isTransferOutcomeUnknown) return CompletionState.Failed(PreviewFailure.TransferOutcomeUnknown)
        if (isEarlierSendUnresolved) return CompletionState.WithdrawalInProgress
        outcomeToAcknowledge = emptyList()
        return null
    }

    /** [onOrderSpent] runs once the order can take no other transfer: it is paid, or its transfer already reported. */
    suspend fun pay(transfer: MoonpayTransfer, onOrderSpent: () -> Unit, onState: (CompletionState) -> Unit) {
        var isTransferReported = false
        val result = bankWithdrawTransfer.send(
            userWalletId = userWalletId,
            token = transfer.token,
            request = transfer.request,
            maxNetworkFee = transfer.maxNetworkFee,
            onSigned = {
                isTransferReported = true
                orders.reportTransferSent(userWalletId = userWalletId, draft = transfer.confirmedDraft)
            },
        )
        when (result) {
            is BankWithdrawSendResult.Sent -> {
                outcomeToAcknowledge = listOfNotNull(result.accepted)
                onOrderSpent()
                onState(CompletionState.Completed)
            }
            BankWithdrawSendResult.Cancelled -> onState(CompletionState.Idle)
            BankWithdrawSendResult.NotSent -> {
                if (isTransferReported) onOrderSpent()
                onState(CompletionState.Failed(PreviewFailure.General))
            }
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

    suspend fun acknowledgeOutcome() {
        bankWithdrawTransfer.acknowledge(userWalletId = userWalletId, shown = outcomeToAcknowledge)
        outcomeToAcknowledge = emptyList()
    }
}

private class MoonpayOrderCancellation(
    private val userWalletId: UserWalletId,
    private val orderWatch: MoonpayOrderWatch,
    private val orders: MoonpayWithdrawOrders,
) {

    var rejectedOrderId: String? = null

    private var isRejectedTaken = false

    fun takeRejected(orderId: String?): Boolean {
        if (orderId == null || isRejectedTaken) return false
        isRejectedTaken = true
        rejectedOrderId = orderId
        return true
    }

    /**
     * The partner has already canceled a rejected order: only its draft is left, and it keeps the account's banner
     * until the transfer is dropped or a new order replaces it.
     */
    suspend fun discardRejected(): Boolean {
        rejectedOrderId?.let { orderId -> orders.discardDraft(userWalletId = userWalletId, orderId = orderId) }
        rejectedOrderId = null
        return true
    }

    suspend fun cancel(orderId: String, isAddressIssued: Boolean): Boolean {
        val checkEnd = if (isAddressIssued) CheckEnd.ADDRESS_ISSUED else awaitCheckEnd(orderId)
        return when (checkEnd) {
            CheckEnd.ORDER_CANCELED -> {
                orders.discardDraft(userWalletId = userWalletId, orderId = orderId)
                true
            }
            CheckEnd.ADDRESS_ISSUED,
            CheckEnd.UNRESOLVED,
            -> orders.cancel(userWalletId = userWalletId, orderId = orderId)
                .onRight { orders.awaitCancel(userWalletId = userWalletId, orderId = orderId, timeout = CANCEL_WAIT) }
                .isRight()
        }
    }

    private suspend fun awaitCheckEnd(orderId: String): CheckEnd {
        logger.i("MoonPay payout order $orderId still checks the recipient, its cancel waits for the address")
        return orderWatch.await(
            launch = OrderLaunch.Track(orderId = orderId, status = TangemPayOrder.Status.PROCESSING),
            timeout = ADDRESS_WAIT,
            pick = OrderPollingState::toCheckEnd,
        ).getOrNull() ?: CheckEnd.UNRESOLVED
    }

    private companion object {
        val logger = TangemLogger.withTag("MoonpayOrderCancellation")
        val ADDRESS_WAIT = 30.seconds
        val CANCEL_WAIT = 5.seconds
    }
}

private class MoonpayOrderWatch(
    private val userWalletId: UserWalletId,
    private val startOrderUseCase: StartOrderUseCase,
    private val orderPoller: OrderPoller,
) {

    suspend fun <T : Any> await(
        launch: OrderLaunch,
        timeout: Duration,
        pick: suspend (OrderPollingState) -> T?,
    ): Either<TangemPayApiError, T?> = either {
        val runningOrder = startOrderUseCase(userWalletId = userWalletId, launch = launch).bind()
        try {
            withTimeoutOrNull(timeout) { runningOrder.state.mapNotNull(pick).first() }
        } finally {
            withContext(NonCancellable) { orderPoller.stopAndForget(runningOrder.ref) }
        }
    }
}

private data class MoonpayTransfer(
    val token: CryptoCurrency.Token,
    val request: BankWithdrawSendRequest,
    val maxNetworkFee: BigDecimal,
    val confirmedDraft: MoonpayWithdrawDraft,
)

private fun RecipientCheckAnalyticsSender.sendCheckFinished(
    attempt: OrderAttempt,
    orderId: String,
    orderCreatedAtMillis: Long?,
    result: RecipientCheckResult,
    request: PayoutRequest,
) {
    if (attempt.isResumed) return
    val createdAtMillis = orderCreatedAtMillis ?: attempt.withdrawDraft?.createdAtMillis ?: return
    send(
        orderId = orderId,
        orderCreatedAtMillis = createdAtMillis,
        rail = request.destination.rail,
        result = result,
        shownOn = RecipientCheckScreen.WAIT_SCREEN,
    )
}

private fun OrderPollingState.toCheckOutcome(): CheckOutcome? = when (this) {
    OrderPollingState.Pending -> null
    is OrderPollingState.Loaded -> order.toCheckOutcome()
    OrderPollingState.NotFound,
    OrderPollingState.Stopped,
    -> CheckOutcome.Lost
}

private fun TangemPayOrder.toCheckOutcome(): CheckOutcome? = when (val state = toMoonpayOfframpState()) {
    is MoonpayOfframpOrderState.Processing -> null
    is MoonpayOfframpOrderState.AwaitingTransfer -> CheckOutcome.Ready(
        ReadyOrder(
            id = id,
            depositAddress = state.depositAddress,
            bankAccountId = (details as? OrderDetails.BankOfframpMoonpay)?.bankAccountId,
            createdAtMillis = createdAt?.millis,
        ),
    )
    MoonpayOfframpOrderState.Canceled,
    MoonpayOfframpOrderState.Failed,
    -> CheckOutcome.Rejected(orderId = id, createdAtMillis = createdAt?.millis)
    MoonpayOfframpOrderState.Completed,
    null,
    -> CheckOutcome.Lost
}

private fun OrderPollingState.toCheckEnd(): CheckEnd? = when (this) {
    OrderPollingState.Pending -> null
    is OrderPollingState.Loaded -> when (order.toMoonpayOfframpState()) {
        is MoonpayOfframpOrderState.Processing -> null
        is MoonpayOfframpOrderState.AwaitingTransfer -> CheckEnd.ADDRESS_ISSUED
        MoonpayOfframpOrderState.Canceled,
        MoonpayOfframpOrderState.Failed,
        -> CheckEnd.ORDER_CANCELED
        MoonpayOfframpOrderState.Completed,
        null,
        -> CheckEnd.UNRESOLVED
    }
    OrderPollingState.NotFound,
    OrderPollingState.Stopped,
    -> CheckEnd.UNRESOLVED
}

private fun TangemPayOrder.isFor(request: PayoutRequest, productInstanceId: String): Boolean {
    val orderDetails = details as? OrderDetails.BankOfframpMoonpay ?: return false
    if (orderDetails.productInstanceId != productInstanceId) return false
    val requestedBankAccountId = request.savedBankAccountId ?: return true
    return orderDetails.bankAccountId == null || orderDetails.bankAccountId == requestedBankAccountId
}

private fun PayoutRequest.newWithdrawDraft(
    orderId: String,
    productInstanceId: String,
    createdAtMillis: Long,
    transferReportKey: String,
) = MoonpayWithdrawDraft(
    orderId = orderId,
    productInstanceId = productInstanceId,
    amount = charge.amount,
    railFee = charge.railFee,
    networkFee = networkFee,
    currency = destination.fee.currency,
    recipientName = recipientDetails.beneficiary.toFullName(),
    accountNumberTail = recipientDetails.accountNumber.filterNot(Char::isWhitespace)
        .takeLast(ACCOUNT_NUMBER_TAIL_LENGTH),
    createdAtMillis = createdAtMillis,
    transferReportKey = transferReportKey,
    recipient = newRecipientDetails,
)

private fun PayoutRequest.newAttempt(resumedOrderId: String?) = OrderAttempt(
    recipient = recipient,
    idempotencyKey = newKey(),
    orderId = resumedOrderId,
    isResumed = resumedOrderId != null,
)

private fun newKey(): String = UUID.randomUUID().toString()

private fun ReadyOrder.isPayableWith(token: CryptoCurrency.Token): Boolean =
    runCatching { token.network.toBlockchain().validateAddress(depositAddress) }.getOrDefault(false)

private fun BankWithdrawDraft.toPayoutRequest(): PayoutRequest? {
    val charge = scheduledCharge() ?: return null
    val destination = destination ?: return null
    val token = source?.token ?: return null
    val recipient = toRecipient() ?: return null
    val recipientDetails = recipientDetails() ?: return null
    return PayoutRequest(
        recipient = recipient,
        recipientDetails = recipientDetails,
        charge = charge,
        destination = destination,
        token = token,
        networkFee = networkFee,
        resumedOrderId = resumedOrderIdFor(recipient),
        rejectedOrderId = (entry as? BankWithdrawEntry.RejectedRecipient)?.orderId,
    )
}

private fun BankWithdrawDraft.resumedOrderIdFor(recipient: BankOfframpRecipient): String? {
    val resumed = entry as? BankWithdrawEntry.Saved ?: return null
    return resumed.resumedOrderId.takeIf { recipient == BankOfframpRecipient.Saved(resumed.bankAccountId) }
}

private fun MoonpayWithdrawDraft.withChargeOf(request: PayoutRequest) = copy(
    amount = request.charge.amount,
    railFee = request.charge.railFee,
    networkFee = request.networkFee,
)

private data class PayoutRequest(
    val recipient: BankOfframpRecipient,
    val recipientDetails: BankAccountDetails,
    val charge: BankWithdrawCharge.Scheduled,
    val destination: OfframpDestination,
    val token: CryptoCurrency.Token,
    val networkFee: BigDecimal,
    val resumedOrderId: String?,
    val rejectedOrderId: String?,
) {
    val newRecipientDetails: BankAccountDetails? get() = (recipient as? BankOfframpRecipient.New)?.details

    val savedBankAccountId: String? get() = (recipient as? BankOfframpRecipient.Saved)?.bankAccountId
}

private data class OrderAttempt(
    val recipient: BankOfframpRecipient,
    val idempotencyKey: String,
    val orderId: String? = null,
    val withdrawDraft: MoonpayWithdrawDraft? = null,
    val ready: ReadyOrder? = null,
    val isResumed: Boolean = false,
)

private data class ReadyOrder(
    val id: String,
    val depositAddress: String,
    val bankAccountId: String?,
    val createdAtMillis: Long?,
)

private sealed interface CheckOutcome {
    data class Ready(val order: ReadyOrder) : CheckOutcome
    data class Rejected(val orderId: String, val createdAtMillis: Long?) : CheckOutcome
    data object Lost : CheckOutcome
    data class Foreign(val orderId: String) : CheckOutcome
    data object AlreadyPaid : CheckOutcome
}

private enum class CheckEnd { ADDRESS_ISSUED, ORDER_CANCELED, UNRESOLVED }

private const val ACCOUNT_NUMBER_TAIL_LENGTH = 4