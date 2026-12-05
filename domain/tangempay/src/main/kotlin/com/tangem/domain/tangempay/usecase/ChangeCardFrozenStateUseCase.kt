package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import com.tangem.core.error.UniversalError
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.model.toTangemPayOrderStatus
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.awaitTerminal
import com.tangem.domain.tangempay.order.isCompleted
import com.tangem.domain.tangempay.repository.TangemPayCardDetailsRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase

class ChangeCardFrozenStateUseCase(
    private val cardDetailsRepository: TangemPayCardDetailsRepository,
    private val startOrderUseCase: StartOrderUseCase,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        card: TangemPayCard,
        isFreezing: Boolean,
    ): Either<UniversalError, Unit> = either {
        val orderInfo = freezeCard(userWalletId = userWalletId, cardId = card.id, isFreezing = isFreezing)
        val runningOrder = startOrderUseCase(
            userWalletId = userWalletId,
            launch = OrderLaunch.Track(
                orderId = orderInfo.orderId,
                status = orderInfo.orderStatus.toTangemPayOrderStatus(),
                details = if (isFreezing) {
                    OrderDetails.CardFreeze(productInstanceId = card.productInstanceId)
                } else {
                    OrderDetails.CardUnfreeze(productInstanceId = card.productInstanceId)
                },
            ),
        ).bind()

        if (!runningOrder.awaitTerminal().isCompleted) {
            raise(TangemPayApiError.Unspecified)
        }
    }

    private suspend fun Raise<UniversalError>.freezeCard(
        userWalletId: UserWalletId,
        cardId: String,
        isFreezing: Boolean,
    ): TangemPayOrderInfo {
        return if (isFreezing) {
            cardDetailsRepository.freezeCard(userWalletId, cardId).bind()
        } else {
            cardDetailsRepository.unfreezeCard(userWalletId, cardId).bind()
        }
    }
}