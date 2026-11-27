package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.model.toTangemPayOrderStatus
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.awaitTerminal
import com.tangem.domain.tangempay.order.isCompleted
import com.tangem.domain.tangempay.repository.TangemPayCloseCardRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
class CloseTangemPayCardUseCase(
    private val closeCardRepository: TangemPayCloseCardRepository,
    private val startOrderUseCase: StartOrderUseCase,
    @RemoveWithToggle(toggleName = "AND_19790_ORDER_FRAMEWORK_CARD_CLOSE_REISSUE_ENABLED")
    private val startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
    @RemoveWithToggle(toggleName = "AND_19790_ORDER_FRAMEWORK_CARD_CLOSE_REISSUE_ENABLED")
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    private val appCoroutineScope: AppCoroutineScope,
) {
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        card: TangemPayCard,
        onOrderEnded: suspend (isCompleted: Boolean) -> Unit = {},
    ): Either<TangemPayApiError, Unit> = either {
        val order = closeCardRepository.closeCard(userWalletId, card.id).bind()

        if (tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled) {
            trackViaOrderFramework(
                userWalletId = userWalletId,
                productInstanceId = card.productInstanceId,
                order = order,
                onOrderEnded = onOrderEnded,
            )
        } else {
            trackViaLegacyPolling(
                userWalletId = userWalletId,
                cardId = card.id,
                order = order,
                onOrderEnded = onOrderEnded,
            )
        }
    }

    private suspend fun Raise<TangemPayApiError>.trackViaOrderFramework(
        userWalletId: UserWalletId,
        productInstanceId: String,
        order: TangemPayOrderInfo,
        onOrderEnded: suspend (isCompleted: Boolean) -> Unit,
    ) {
        val runningOrder = startOrderUseCase(
            userWalletId = userWalletId,
            launch = OrderLaunch.Track(
                orderId = order.orderId,
                status = order.orderStatus.toTangemPayOrderStatus(),
                details = OrderDetails.CardClose(productInstanceId = productInstanceId),
            ),
        ).bind()

        appCoroutineScope.launch {
            onOrderEnded(runningOrder.awaitTerminal().isCompleted)
        }
    }

    @RemoveWithToggle(toggleName = "AND_19790_ORDER_FRAMEWORK_CARD_CLOSE_REISSUE_ENABLED")
    private suspend fun Raise<TangemPayApiError>.trackViaLegacyPolling(
        userWalletId: UserWalletId,
        cardId: String,
        order: TangemPayOrderInfo,
        onOrderEnded: suspend (isCompleted: Boolean) -> Unit,
    ) {
        if (order.orderStatus == OrderStatus.CANCELED) {
            raise(TangemPayApiError.Unspecified)
        }

        closeCardRepository.storeCloseOrderId(cardId, order.orderId)
        paymentAccountStatusFetcher.invoke(userWalletId)

        appCoroutineScope.launch {
            val isCompleted = startTangemPayOrderPollingUseCase(
                order = order,
                userWalletId = userWalletId,
                onOrderStateChange = { newOrder ->
                    if (newOrder.orderStatus.isTerminal) {
                        closeCardRepository.removeCloseOrderId(cardId)
                    }
                },
            )
            onOrderEnded(isCompleted)
        }
    }
}