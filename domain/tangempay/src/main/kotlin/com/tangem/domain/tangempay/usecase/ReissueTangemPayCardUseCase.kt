package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.either
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.toTangemPayOrderStatus
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.repository.TangemPayReissueCardRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase

class ReissueTangemPayCardUseCase(
    private val reissueCardRepository: TangemPayReissueCardRepository,
    private val startOrderUseCase: StartOrderUseCase,
) {
    suspend operator fun invoke(userWalletId: UserWalletId, card: TangemPayCard): Either<TangemPayApiError, Unit> =
        either {
            val order = reissueCardRepository.reissueCard(userWalletId, card.id).bind()

            startOrderUseCase(
                userWalletId = userWalletId,
                launch = OrderLaunch.Track(
                    orderId = order.orderId,
                    status = order.orderStatus.toTangemPayOrderStatus(),
                    details = OrderDetails.CardReissueVirtual(productInstanceId = card.productInstanceId),
                ),
            ).bind()
        }
}