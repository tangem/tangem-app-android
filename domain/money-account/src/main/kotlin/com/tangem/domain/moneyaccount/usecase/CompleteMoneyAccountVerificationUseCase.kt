package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.UUID

class CompleteMoneyAccountVerificationUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
    private val appCoroutineScope: AppCoroutineScope,
) {
    suspend operator fun invoke(userWalletId: UserWalletId, orderId: String): Either<TangemPayApiError, Unit> {
        return orderRepository.completeAccountIssueVerificationAction(
            userWalletId = userWalletId,
            orderId = orderId,
            idempotencyKey = UUID.randomUUID().toString(),
        ).onRight {
            appCoroutineScope.launch { pollTangemPayAccountStatusesUseCase(userWalletId).collect() }
        }
    }
}