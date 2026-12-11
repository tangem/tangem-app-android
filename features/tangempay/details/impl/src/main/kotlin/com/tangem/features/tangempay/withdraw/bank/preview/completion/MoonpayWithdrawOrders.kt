package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.MoonpayOfframpOrderState
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.toMoonpayOfframpState
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.domain.tangempay.usecase.bankofframp.ReportMoonpayTransferSentUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class MoonpayWithdrawOrders @Inject constructor(
    private val orderRepository: TangemPayOrderRepository,
    private val bankOfframpOrderRepository: BankOfframpOrderRepository,
    private val draftStore: MoonpayWithdrawDraftStore,
    private val reportMoonpayTransferSentUseCase: ReportMoonpayTransferSentUseCase,
    private val appCoroutineScope: AppCoroutineScope,
) {

    suspend fun findDraft(userWalletId: UserWalletId, orderId: String): MoonpayWithdrawDraft? =
        readDrafts(userWalletId).firstOrNull { it.orderId == orderId }

    suspend fun saveDraft(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
        runSuspendCatching { draftStore.save(userWalletId, draft) }
            .onFailure { logger.e("Draft of MoonPay payout order ${draft.orderId} cannot be saved", it) }
    }

    suspend fun discardDraft(userWalletId: UserWalletId, orderId: String) {
        runSuspendCatching { draftStore.remove(userWalletId, orderId) }
            .onFailure { logger.e("Draft of MoonPay payout order $orderId cannot be removed", it) }
    }

    suspend fun reportTransferSent(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
        saveDraft(userWalletId, draft.copy(isTransferSigned = true))
        appCoroutineScope.launch { reportMoonpayTransferSentUseCase(userWalletId = userWalletId, draft = draft) }
    }

    suspend fun cancel(userWalletId: UserWalletId, orderId: String): Either<BankOfframpError, Unit> =
        bankOfframpOrderRepository.cancelOrder(userWalletId = userWalletId, orderId = orderId)
            .onLeft { logger.e("MoonPay payout order $orderId cannot be canceled: $it") }
            .onRight {
                logger.i("MoonPay payout order $orderId canceled")
                discardDraft(userWalletId, orderId)
            }

    suspend fun readOrder(userWalletId: UserWalletId, orderId: String): Either<TangemPayApiError, TangemPayOrder> =
        orderRepository.getOrder(userWalletId = userWalletId, orderId = orderId)
            .onLeft { logger.e("MoonPay payout order $orderId cannot be read: $it") }

    suspend fun findBankAccountId(userWalletId: UserWalletId, orderId: String): String? =
        readOrder(userWalletId = userWalletId, orderId = orderId)
            .getOrNull()
            ?.let { order -> (order.details as? OrderDetails.BankOfframpMoonpay)?.bankAccountId }

    suspend fun findActiveOrder(
        userWalletId: UserWalletId,
        productInstanceId: String,
    ): Either<TangemPayApiError, ActiveMoonpayOrder?> = either {
        val order = orderRepository.findOrders(
            userWalletId = userWalletId,
            types = setOf(TangemPayOrder.Type.BANK_OFFRAMP_MOONPAY),
            statuses = setOf(TangemPayOrder.Status.NEW, TangemPayOrder.Status.PROCESSING),
        )
            .onLeft { logger.e("Active MoonPay payout orders cannot be read: $it") }
            .bind()
            .filter { it.isOf(productInstanceId) }
            .maxByOrNull { it.createdAt?.millis ?: Long.MIN_VALUE }
            ?: return@either null
        ActiveMoonpayOrder(
            orderId = order.id,
            isAwaitingTransfer = order.toMoonpayOfframpState() is MoonpayOfframpOrderState.AwaitingTransfer,
            draft = findDraft(userWalletId = userWalletId, orderId = order.id),
        )
    }

    /** Unfinished and canceled payout orders of the account, each with the draft this device keeps for it. */
    suspend fun findPayouts(userWalletId: UserWalletId, productInstanceId: String): List<MoonpayPayout>? {
        val orders = orderRepository.findOrders(
            userWalletId = userWalletId,
            types = setOf(TangemPayOrder.Type.BANK_OFFRAMP_MOONPAY),
            statuses = setOf(
                TangemPayOrder.Status.NEW,
                TangemPayOrder.Status.PROCESSING,
                TangemPayOrder.Status.CANCELED,
            ),
        )
            .onLeft { logger.e("MoonPay payout orders cannot be read: $it") }
            .getOrNull()
            ?: return null
        val drafts = readDrafts(userWalletId).associateBy(MoonpayWithdrawDraft::orderId)
        return orders
            .filter { it.isOf(productInstanceId) }
            .map { order -> MoonpayPayout(order = order, draft = drafts[order.id]) }
    }

    suspend fun awaitCancel(userWalletId: UserWalletId, orderId: String, timeout: Duration) {
        val isEnded = withTimeoutOrNull(timeout) {
            while (!isOrderEnded(userWalletId = userWalletId, orderId = orderId)) {
                delay(CANCEL_READ_INTERVAL)
            }
        } != null
        if (!isEnded) logger.i("MoonPay payout order $orderId still not canceled after $timeout")
    }

    private suspend fun isOrderEnded(userWalletId: UserWalletId, orderId: String): Boolean =
        orderRepository.getOrder(userWalletId = userWalletId, orderId = orderId).fold(
            ifLeft = { error -> error == TangemPayApiError.OrderNotFound },
            ifRight = { order -> order.status.isTerminal },
        )

    private suspend fun readDrafts(userWalletId: UserWalletId): List<MoonpayWithdrawDraft> =
        runSuspendCatching { draftStore.getAll(userWalletId) }
            .onFailure { logger.e("Drafts of MoonPay payout orders cannot be read", it) }
            .getOrNull()
            .orEmpty()

    private fun TangemPayOrder.isOf(productInstanceId: String): Boolean =
        (details as? OrderDetails.BankOfframpMoonpay)?.productInstanceId == productInstanceId

    private companion object {
        val logger = TangemLogger.withTag("MoonpayWithdrawOrders")
        val CANCEL_READ_INTERVAL = 1.seconds
    }
}

internal data class MoonpayPayout(
    val order: TangemPayOrder,
    val draft: MoonpayWithdrawDraft?,
)

internal data class ActiveMoonpayOrder(
    val orderId: String,
    val isAwaitingTransfer: Boolean,
    val draft: MoonpayWithdrawDraft?,
)