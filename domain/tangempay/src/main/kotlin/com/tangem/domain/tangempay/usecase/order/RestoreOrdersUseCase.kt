package com.tangem.domain.tangempay.usecase.order

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.OrdersStore
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

class RestoreOrdersUseCase(
    private val orderRepository: TangemPayOrderRepository,
    private val ordersStore: OrdersStore,
    private val orderPoller: OrderPoller,
    private val onboardingRepository: OnboardingRepository,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
) {
    suspend operator fun invoke(userWalletId: UserWalletId) {
        if (!onboardingRepository.isTangemPayInitialDataProduced(userWalletId)) return

        ordersStore.getAll(userWalletId).forEach { orderRef ->
            orderPoller.launchPolling(orderRef = orderRef, initialSnapshot = null)
        }

        val activeOrders = findActiveOrders(userWalletId) ?: return

        val savedOrders = ordersStore.getAll(userWalletId)
        activeOrders
            .associateBy { order -> OrderRef(userWalletId = userWalletId, id = order.id) }
            .filterKeys { orderRef -> orderRef !in savedOrders }
            .forEach { (orderRef, order) ->
                ordersStore.save(orderRef)
                orderPoller.launchPolling(orderRef = orderRef, initialSnapshot = order)
            }
    }

    private suspend fun findActiveOrders(userWalletId: UserWalletId): List<TangemPayOrder>? {
        while (true) {
            orderRepository.findOrders(
                userWalletId = userWalletId,
                types = supportedTypes(),
                statuses = setOf(
                    TangemPayOrder.Status.NEW,
                    TangemPayOrder.Status.PROCESSING,
                ),
            ).onRight { orders ->
                return orders
            }.onLeft { error ->
                if (!error.isRetryable()) return null
            }
            delay(5.seconds)
        }
    }

    private fun supportedTypes(): Set<TangemPayOrder.Type> {
        return buildSet {
            addAll(FROZEN_STATE_TYPES)
            if (tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled) addAll(CARD_CLOSE_REISSUE_TYPES)
            if (tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled) addAll(PLASTIC_TYPES)
        }
    }

    private companion object {
        val FROZEN_STATE_TYPES = setOf(
            TangemPayOrder.Type.CARD_FREEZE,
            TangemPayOrder.Type.CARD_UNFREEZE,
        )

        @RemoveWithToggle(toggleName = "AND_19790_ORDER_FRAMEWORK_CARD_CLOSE_REISSUE_ENABLED")
        val CARD_CLOSE_REISSUE_TYPES = setOf(
            TangemPayOrder.Type.CARD_CLOSE,
            TangemPayOrder.Type.CARD_REISSUE_VIRTUAL,
        )

        @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
        val PLASTIC_TYPES = setOf(
            TangemPayOrder.Type.CARD_ACTIVATION_PLASTIC,
            TangemPayOrder.Type.CARD_REISSUE_PLASTIC,
        )
    }
}