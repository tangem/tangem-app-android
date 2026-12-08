package com.tangem.domain.tangempay.usecase.bankofframp

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay

class ReportMoonpayTransferSentUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val draftStore: MoonpayWithdrawDraftStore,
) {

    suspend operator fun invoke(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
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
                    discardDraft(userWalletId = userWalletId, orderId = draft.orderId)
                    return
                }
                TangemPayApiError.OrderNotFound -> {
                    logger.e("MoonPay payout order ${draft.orderId} no longer awaits a transfer report")
                    discardDraft(userWalletId = userWalletId, orderId = draft.orderId)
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

    suspend fun reportSigned(userWalletId: UserWalletId) {
        runSuspendCatching { draftStore.getAll(userWalletId) }
            .onFailure { logger.e("Drafts of MoonPay payout orders cannot be read", it) }
            .getOrNull()
            .orEmpty()
            .filter(MoonpayWithdrawDraft::isTransferSigned)
            .forEach { draft -> invoke(userWalletId = userWalletId, draft = draft) }
    }

    private suspend fun discardDraft(userWalletId: UserWalletId, orderId: String) {
        runSuspendCatching { draftStore.remove(userWalletId, orderId) }
            .onFailure { logger.e("Draft of MoonPay payout order $orderId cannot be removed", it) }
    }

    private companion object {
        val logger = TangemLogger.withTag("ReportMoonpayTransferSentUseCase")
        const val MAX_REPORT_ATTEMPTS = 6
        const val FIRST_RETRY_DELAY_MILLIS = 2_000L
        const val MAX_RETRY_DELAY_MILLIS = 30_000L
    }
}