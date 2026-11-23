package com.tangem.domain.tangempay.usecase.order

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.*

class StartOrderUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val orderPoller: OrderPoller,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        launch: OrderLaunch,
    ): Either<TangemPayApiError, RunningOrder> = either {
        val (orderId, initialSnapshot) = when (launch) {
            is OrderLaunch.Create -> {
                val order = orderRepository.createOrder(
                    userWalletId = userWalletId,
                    request = launch.request,
                    idempotencyKey = launch.idempotencyKey,
                ).bind()
                order.id to order
            }
            is OrderLaunch.Track -> launch.orderId to launch.toInitialSnapshot()
        }

        if (initialSnapshot.status == TangemPayOrder.Status.CANCELED) {
            raise(TangemPayApiError.Unspecified)
        }

        val orderRef = OrderRef(userWalletId = userWalletId, id = orderId)
        RunningOrder(
            ref = orderRef,
            state = orderPoller.startPolling(
                orderRef = orderRef,
                initialSnapshot = initialSnapshot,
            ),
        )
    }

    private fun OrderLaunch.Track.toInitialSnapshot(): TangemPayOrder {
        return TangemPayOrder(
            id = orderId,
            status = status,
            step = OrderStep.UNKNOWN,
            details = details ?: OrderDetails.Unknown,
        )
    }
}