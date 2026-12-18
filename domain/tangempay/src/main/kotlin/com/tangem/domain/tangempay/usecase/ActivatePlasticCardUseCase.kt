package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CardActivationOrder
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.isValidCardLastDigits
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase

class ActivatePlasticCardUseCase(
    private val startOrderUseCase: StartOrderUseCase,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        activationOrder: CardActivationOrder,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit> = either {
        ensure(activationOrder.lastFourDigits.isValidCardLastDigits()) { TangemPayApiError.Unspecified }

        startOrderUseCase(
            userWalletId = userWalletId,
            launch = OrderLaunch.Create(
                request = CustomerOrderRequest.CardActivation(order = activationOrder),
                idempotencyKey = idempotencyKey,
            ),
        ).bind()
    }
}