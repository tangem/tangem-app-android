package com.tangem.domain.tangempay.usecase.order

import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.ActiveOrdersRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class ApplyActiveOrdersUseCase(
    private val activeOrdersRegistry: ActiveOrdersRegistry,
) {
    operator fun invoke(
        userWalletId: UserWalletId,
        statuses: Flow<AccountStatus.Payment>,
    ): Flow<AccountStatus.Payment> {
        return combine(statuses, activeOrdersRegistry.observe(userWalletId)) { status, activeOrders ->
            status.copy(value = status.value.withActiveOrders(activeOrders))
        }
    }

    private fun PaymentAccountStatusValue.withActiveOrders(
        activeOrders: List<TangemPayOrder>,
    ): PaymentAccountStatusValue {
        if (this !is PaymentAccountStatusValue.Loaded || activeOrders.isEmpty()) return this
        return copy(
            cards = cards.applyOrders(activeOrders),
        )
    }

    private fun List<TangemPayCard>.applyOrders(activeOrders: List<TangemPayOrder>): List<TangemPayCard> {
        val frozenStateOrdersProductInstanceIds = activeOrders.mapNotNullTo(mutableSetOf()) { order ->
            when (order.details) {
                is OrderDetails.CardFreeze -> order.details.productInstanceId
                is OrderDetails.CardUnfreeze -> order.details.productInstanceId
                else -> null
            }
        }
        val closingProductInstanceIds = activeOrders.mapNotNullTo(mutableSetOf()) { order ->
            when (order.details) {
                is OrderDetails.CardClose -> order.details.productInstanceId
                else -> null
            }
        }
        val reissuingProductInstanceIds = activeOrders.mapNotNullTo(mutableSetOf()) { order ->
            when (order.details) {
                is OrderDetails.CardReissueVirtual -> order.details.productInstanceId
                is OrderDetails.CardReissuePlastic -> order.details.sourceProductInstanceId
                else -> null
            }
        }
        val activatingProductInstanceIds = activeOrders.mapNotNullTo(mutableSetOf()) { order ->
            (order.details as? OrderDetails.CardActivationPlastic)?.productInstanceId
        }
        return map { card ->
            card.copy(
                frozenState = if (card.productInstanceId in frozenStateOrdersProductInstanceIds) {
                    TangemPayCardFrozenState.Pending
                } else {
                    card.frozenState
                },
                state = when {
                    card.productInstanceId in closingProductInstanceIds -> TangemPayCardState.Closing
                    card.productInstanceId in reissuingProductInstanceIds -> TangemPayCardState.Reissuing
                    card.productInstanceId in activatingProductInstanceIds &&
                        card.state == TangemPayCardState.Delivering -> TangemPayCardState.Activating
                    else -> card.state
                },
            )
        }
    }
}