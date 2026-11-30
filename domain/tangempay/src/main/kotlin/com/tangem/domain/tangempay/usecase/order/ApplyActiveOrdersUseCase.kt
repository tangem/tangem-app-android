package com.tangem.domain.tangempay.usecase.order

import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.ActiveOrdersRegistry
import com.tangem.domain.tangempay.usecase.order.effect.CardActivatingEffect
import com.tangem.domain.tangempay.usecase.order.effect.CardClosingEffect
import com.tangem.domain.tangempay.usecase.order.effect.CardFrozenStatePendingEffect
import com.tangem.domain.tangempay.usecase.order.effect.CardReissuingEffect
import com.tangem.domain.tangempay.usecase.order.effect.OrderEffect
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
            status.copy(value = status.value.applyOrders(activeOrders))
        }
    }

    private fun PaymentAccountStatusValue.applyOrders(activeOrders: List<TangemPayOrder>): PaymentAccountStatusValue {
        if (activeOrders.isEmpty()) return this
        val orders = activeOrders.map(TangemPayOrder::details)
        return ORDER_EFFECTS.foldRight(this) { effect, value -> effect.apply(value, orders) }
    }

    private companion object {
        val ORDER_EFFECTS: List<OrderEffect> = listOf(
            // Highest priority: applied last, overrides the effects below
            CardClosingEffect,
            CardReissuingEffect,
            CardFrozenStatePendingEffect,
            CardActivatingEffect,
            // Lowest priority: applied first, overridden by the effects above
        )
    }
}