package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.util.UUID

class AcceptMoneyAccountTermsUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase,
    private val appCoroutineScope: AppCoroutineScope,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        orderId: String,
        documentIds: List<String>,
    ): Either<TangemPayApiError, Unit> {
        return orderRepository.acceptAccountIssueTerms(
            userWalletId = userWalletId,
            orderId = orderId,
            documentIds = documentIds,
            idempotencyKey = UUID.randomUUID().toString(),
        ).onRight {
            appCoroutineScope.launch { pollTangemPayAccountStatusesUseCase(userWalletId).collect() }
        }
    }
}