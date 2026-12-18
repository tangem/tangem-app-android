package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase

class ReissuePlasticCardUseCase(
    private val startOrderUseCase: StartOrderUseCase,
) {
    @Suppress("LongParameterList")
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        sourceProductInstanceId: String,
        sourceCardId: String,
        plasticCardOrder: PlasticCardOrder,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit> = either {
        startOrderUseCase(
            userWalletId = userWalletId,
            launch = OrderLaunch.Create(
                request = CustomerOrderRequest.PlasticCardReissue(
                    sourceProductInstanceId = sourceProductInstanceId,
                    order = plasticCardOrder,
                ),
                idempotencyKey = idempotencyKey,
            ),
        ).bind()
    }
}