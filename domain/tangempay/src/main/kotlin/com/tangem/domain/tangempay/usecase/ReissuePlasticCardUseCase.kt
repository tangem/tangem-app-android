package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.catch
import arrow.core.raise.either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.domain.tangempay.repository.TangemPayReissueCardRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.domain.tangempay.util.OrderResolver
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch

@Suppress("LongParameterList")
class ReissuePlasticCardUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val startOrderUseCase: StartOrderUseCase,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val customerOrderRepository: CustomerOrderRepository,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val reissueCardRepository: TangemPayReissueCardRepository,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private val appCoroutineScope: AppCoroutineScope,
) {
    @Suppress("LongParameterList")
    suspend operator fun invoke(
        userWalletId: UserWalletId,
        sourceProductInstanceId: String,
        sourceCardId: String,
        plasticCardOrder: PlasticCardOrder,
        idempotencyKey: String,
    ): Either<TangemPayApiError, Unit> = either {
        if (tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled) {
            reissueViaOrderFramework(
                userWalletId = userWalletId,
                sourceProductInstanceId = sourceProductInstanceId,
                plasticCardOrder = plasticCardOrder,
                idempotencyKey = idempotencyKey,
            )
        } else {
            reissueViaLegacyPolling(
                userWalletId = userWalletId,
                sourceProductInstanceId = sourceProductInstanceId,
                sourceCardId = sourceCardId,
                plasticCardOrder = plasticCardOrder,
                idempotencyKey = idempotencyKey,
            )
        }
    }

    private suspend fun Raise<TangemPayApiError>.reissueViaOrderFramework(
        userWalletId: UserWalletId,
        sourceProductInstanceId: String,
        plasticCardOrder: PlasticCardOrder,
        idempotencyKey: String,
    ) {
        val activeOrders = orderRepository.findOrders(
            userWalletId = userWalletId,
            types = setOf(TangemPayOrder.Type.CARD_REISSUE_PLASTIC),
            statuses = setOf(TangemPayOrder.Status.NEW, TangemPayOrder.Status.PROCESSING),
        ).bind()

        // TODO v_rodionov: replace with backend error
        val hasConflictingOrder = activeOrders.any { order ->
            !order.status.isTerminal &&
                (order.details as? OrderDetails.CardReissuePlastic)?.sourceProductInstanceId == sourceProductInstanceId
        }
        if (hasConflictingOrder) raise(TangemPayApiError.CardReissuePlasticActiveOrderExists)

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

    @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
    private suspend fun Raise<TangemPayApiError>.reissueViaLegacyPolling(
        userWalletId: UserWalletId,
        sourceProductInstanceId: String,
        sourceCardId: String,
        plasticCardOrder: PlasticCardOrder,
        idempotencyKey: String,
    ) {
        val activeOrders = catch(
            block = {
                customerOrderRepository
                    .findOrders(
                        userWalletId = userWalletId,
                        types = setOf(OrderType.CARD_REISSUE_PLASTIC_RAIN),
                        statuses = OrderStatus.activeStatuses,
                    )
                    .bind()
            },
            catch = { handleError(it) },
        )

        val conflictingOrder = OrderResolver.selectActiveBySource(
            orders = activeOrders,
            type = OrderType.CARD_REISSUE_PLASTIC_RAIN,
            sourceProductInstanceId = sourceProductInstanceId,
        )
        if (conflictingOrder != null) raise(TangemPayApiError.CardReissuePlasticActiveOrderExists)

        val order = catch(
            block = {
                customerOrderRepository
                    .createOrder(
                        userWalletId = userWalletId,
                        request = CustomerOrderRequest.PlasticCardReissue(
                            sourceProductInstanceId = sourceProductInstanceId,
                            order = plasticCardOrder,
                        ),
                        idempotencyKey = idempotencyKey,
                    )
                    .bind()
            },
            catch = { handleError(it) },
        )

        reissueCardRepository.storeReissueOrderId(sourceCardId, order.id)

        appCoroutineScope.launch {
            startTangemPayOrderPollingUseCase(
                order = TangemPayOrderInfo.fromOrder(order),
                userWalletId = userWalletId,
                onOrderStateChange = { newOrder ->
                    if (newOrder.orderStatus.isTerminal) {
                        reissueCardRepository.removeReissueOrderId(sourceCardId)
                    }
                },
            )
        }
    }

    private fun Raise<TangemPayApiError>.handleError(throwable: Throwable): Nothing {
        TangemLogger.e("Error in ReissuePlasticCardUseCase", throwable)
        raise(TangemPayApiError.Unspecified)
    }
}