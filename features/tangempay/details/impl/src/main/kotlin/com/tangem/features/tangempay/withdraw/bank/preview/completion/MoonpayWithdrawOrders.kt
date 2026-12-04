package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpError
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.BankOfframpOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

internal class MoonpayWithdrawOrders @Inject constructor(
    private val orderRepository: TangemPayOrderRepository,
    private val bankOfframpOrderRepository: BankOfframpOrderRepository,
    private val draftStore: MoonpayWithdrawDraftStore,
    private val appCoroutineScope: AppCoroutineScope,
) {

    suspend fun findDraft(userWalletId: UserWalletId, orderId: String): MoonpayWithdrawDraft? =
        runSuspendCatching { draftStore.getAll(userWalletId) }
            .onFailure { logger.e("Drafts of MoonPay payout orders cannot be read", it) }
            .getOrNull()
            ?.firstOrNull { it.orderId == orderId }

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
        appCoroutineScope.launch { report(userWalletId = userWalletId, draft = draft) }
    }

    suspend fun cancel(userWalletId: UserWalletId, orderId: String): Either<BankOfframpError, Unit> =
        bankOfframpOrderRepository.cancelOrder(userWalletId = userWalletId, orderId = orderId)
            .onLeft { logger.e("MoonPay payout order $orderId cannot be canceled: $it") }
            .onRight {
                logger.i("MoonPay payout order $orderId canceled")
                discardDraft(userWalletId, orderId)
            }

    private suspend fun report(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
        var retryDelayMillis = FIRST_RETRY_DELAY_MILLIS
        repeat(MAX_REPORT_ATTEMPTS) { attemptIndex ->
            val error = orderRepository.reportBankOfframpTransferSent(
                userWalletId = userWalletId,
                orderId = draft.orderId,
                idempotencyKey = draft.transferReportKey,
            ).leftOrNull()
            when (error) {
                null -> {
                    logger.i("Transfer of MoonPay payout order ${draft.orderId} reported")
                    discardDraft(userWalletId, draft.orderId)
                    return
                }
                TangemPayApiError.OrderNotFound -> {
                    logger.e("MoonPay payout order ${draft.orderId} no longer awaits a transfer report")
                    discardDraft(userWalletId, draft.orderId)
                    return
                }
                else -> logger.e(
                    "Transfer of MoonPay payout order ${draft.orderId} not reported " +
                        "(attempt ${attemptIndex + 1} of $MAX_REPORT_ATTEMPTS): $error",
                )
            }
            if (attemptIndex < MAX_REPORT_ATTEMPTS - 1) {
                delay(retryDelayMillis)
                retryDelayMillis = (retryDelayMillis * 2).coerceAtMost(MAX_RETRY_DELAY_MILLIS)
            }
        }
    }

    private companion object {
        val logger = TangemLogger.withTag("MoonpayWithdrawOrders")
        const val MAX_REPORT_ATTEMPTS = 6
        const val FIRST_RETRY_DELAY_MILLIS = 2_000L
        const val MAX_RETRY_DELAY_MILLIS = 30_000L
    }
}