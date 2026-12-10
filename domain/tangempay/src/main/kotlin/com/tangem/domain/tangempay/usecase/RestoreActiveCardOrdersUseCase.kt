package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.catch
import arrow.core.raise.either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.domain.tangempay.repository.TangemPayIssueCardRepository
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.utils.annotations.RemoveWithToggle
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.launch

/**
 * Restores in-flight card-issuance, plastic card-reissuance and card-activation orders on app launch /
 * when returning to the wallet screen.
 *
 * `findOrders` is the source of truth — a locally stored order id is only a hint that does not

 * survive a force close. This use case re-discovers the active orders and (re)starts polling so each is
 * driven to its terminal state. Only issue orders get their ids persisted, because only those render an
 * "issuing" placeholder card — an activation or reissue order is already reflected by the card's own
 * state, and persisting its id would add a phantom placeholder next to the real card.
 *
 * Non-fatal exceptions are logged and collapsed to [TangemPayApiError.Unspecified]; the caller treats the
 * result as fire-and-forget.
 *
 * @property customerOrderRepository source of truth for active orders.
 * @property issueCardRepository persists issue-order ids for placeholder rendering.
 * @property startTangemPayOrderPollingUseCase drives a restored order to its terminal state.
 */
@Deprecated("Use RestoreOrdersUseCase from the order framework")
class RestoreActiveCardOrdersUseCase(
    private val customerOrderRepository: CustomerOrderRepository,
    private val issueCardRepository: TangemPayIssueCardRepository,
    private val startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase,
    private val tangemPayFeatureToggles: TangemPayFeatureToggles,
    private val appCoroutineScope: AppCoroutineScope,
) {
    suspend operator fun invoke(userWalletId: UserWalletId): Either<TangemPayApiError, Unit> = either {
        val restoredOrderTypes = restoredOrderTypes()
        val orders = catch(
            block = {
                customerOrderRepository.findOrders(
                    userWalletId = userWalletId,
                    types = restoredOrderTypes,
                    statuses = OrderStatus.activeStatuses,
                ).bind()
            },
            catch = { handleError(it) },
        ).filter { it.status.isActive && it.type in restoredOrderTypes }

        orders.forEach { order ->
            if (order.type.isIssuing) {
                issueCardRepository.storeIssueOrderId(userWalletId = userWalletId, orderId = order.id)
            }

            appCoroutineScope.launch {
                startTangemPayOrderPollingUseCase(
                    order = TangemPayOrderInfo.fromOrder(order),
                    userWalletId = userWalletId,
                    onOrderStateChange = { newOrder ->
                        if (newOrder.orderStatus.isTerminal && order.type.isIssuing) {
                            issueCardRepository.removeIssueOrderId(userWalletId, order.id)
                        }
                    },
                )
            }
        }
    }

    private fun restoredOrderTypes(): Set<OrderType> {
        return if (tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled) {
            OrderType.issueCardTypes
        } else {
            OrderType.issueCardTypes + PLASTIC_ORDER_TYPES
        }
    }

    private fun Raise<TangemPayApiError>.handleError(throwable: Throwable): Nothing {
        TangemLogger.e("Error in RestoreActiveCardOrdersUseCase", throwable)
        raise(TangemPayApiError.Unspecified)
    }

    private companion object {
        @RemoveWithToggle(toggleName = "AND_19789_ORDER_FRAMEWORK_PLASTIC_ENABLED")
        val PLASTIC_ORDER_TYPES = setOf(
            OrderType.CARD_REISSUE_PLASTIC_RAIN,
            OrderType.CARD_ACTIVATION_PLASTIC_RAIN,
        )
    }
}