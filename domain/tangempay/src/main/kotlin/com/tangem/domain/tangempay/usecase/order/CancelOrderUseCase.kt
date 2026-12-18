package com.tangem.domain.tangempay.usecase.order

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.order.awaitTerminal
import com.tangem.domain.tangempay.order.isCanceled

class CancelOrderUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val startOrderUseCase: StartOrderUseCase,
) {
    suspend operator fun invoke(userWalletId: UserWalletId, orderId: String): Either<TangemPayApiError, Unit> = either {
        orderRepository.cancelOrder(userWalletId = userWalletId, orderId = orderId).bind()

        val terminalState = startOrderUseCase(
            userWalletId = userWalletId,
            launch = OrderLaunch.Track(orderId = orderId, status = TangemPayOrder.Status.PROCESSING),
        ).bind().awaitTerminal()

        ensure(terminalState.isCanceled || terminalState == OrderPollingState.NotFound) {
            TangemPayApiError.OrderCancelFailed
        }
    }
}