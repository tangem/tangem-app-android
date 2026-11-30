package com.tangem.domain.tangempay.usecase.order.effect

import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.tangempay.model.OrderDetails

internal val CardActivatingEffect = OrderEffect { value, orders ->
    value.updateCards(
        productInstanceIds = orders.mapNotNullTo(mutableSetOf()) { order ->
            when (order) {
                is OrderDetails.CardActivationPlastic -> order.productInstanceId
                else -> null
            }
        },
    ) { card ->
        if (card.state == TangemPayCardState.Delivering) card.copy(state = TangemPayCardState.Activating) else card
    }
}

internal val CardFrozenStatePendingEffect = OrderEffect { value, orders ->
    value.updateCards(
        productInstanceIds = orders.mapNotNullTo(mutableSetOf()) { order ->
            when (order) {
                is OrderDetails.CardFreeze -> order.productInstanceId
                is OrderDetails.CardUnfreeze -> order.productInstanceId
                else -> null
            }
        },
    ) { card -> card.copy(frozenState = TangemPayCardFrozenState.Pending) }
}

internal val CardReissuingEffect = OrderEffect { value, orders ->
    value.updateCards(
        productInstanceIds = orders.mapNotNullTo(mutableSetOf()) { order ->
            when (order) {
                is OrderDetails.CardReissueVirtual -> order.productInstanceId
                is OrderDetails.CardReissuePlastic -> order.sourceProductInstanceId
                else -> null
            }
        },
    ) { card -> card.copy(state = TangemPayCardState.Reissuing) }
}

internal val CardClosingEffect = OrderEffect { value, orders ->
    value.updateCards(
        productInstanceIds = orders.mapNotNullTo(mutableSetOf()) { order ->
            when (order) {
                is OrderDetails.CardClose -> order.productInstanceId
                else -> null
            }
        },
    ) { card -> card.copy(state = TangemPayCardState.Closing) }
}

private inline fun PaymentAccountStatusValue.updateCards(
    productInstanceIds: Set<String>,
    transform: (TangemPayCard) -> TangemPayCard,
): PaymentAccountStatusValue {
    if (this !is PaymentAccountStatusValue.Loaded || productInstanceIds.isEmpty()) return this
    return copy(
        cards = cards.map { card -> if (card.productInstanceId in productInstanceIds) transform(card) else card },
    )
}