package com.tangem.domain.tangempay.util

import com.tangem.domain.tangempay.model.Order
import com.tangem.domain.tangempay.model.OrderType

/**
 * Deterministic order selection:
 * 1. filter by [type];
 * 2. scope: [selectActive] matches by `cardId` (or `productInstanceId` when `cardId` is
 *    missing); [selectActiveBySource] matches reissue orders by `sourceProductInstanceId` instead;
 * 3. pick the latest by `updatedAt` (lexicographic ISO-8601 compare).
 *
 * Returns `null` when no order matches.
 */
@Deprecated("Use TangemPayOrderRepository.findOrders from the order framework")
object OrderResolver {

    fun selectActive(
        orders: List<Order>,
        type: OrderType,
        cardId: String? = null,
        productInstanceId: String? = null,
    ): Order? {
        return orders
            .asSequence()
            .filter { it.isActive }
            .filter { it.type == type }
            .filter { matchesCard(it, cardId, productInstanceId) }
            .maxByOrNull { it.updatedAt.orEmpty() }
    }

    fun selectActiveByTypes(orders: List<Order>, types: Set<OrderType>): Order? {
        return orders
            .asSequence()
            .filter { it.isActive }
            .filter { it.type in types }
            .maxByOrNull { it.updatedAt.orEmpty() }
    }

    fun selectActiveBySource(orders: List<Order>, type: OrderType, sourceProductInstanceId: String): Order? {
        return orders
            .asSequence()
            .filter { it.isActive }
            .filter { it.type == type }
            .filter { it.sourceProductInstanceId == sourceProductInstanceId }
            .maxByOrNull { it.updatedAt.orEmpty() }
    }

    private fun matchesCard(order: Order, cardId: String?, productInstanceId: String?): Boolean {
        // No card scope requested → any card matches.
        if (cardId == null && productInstanceId == null) return true
        // Card-scope requested but order isn't card-scoped → no match.
        if (!order.isCardScoped) return false
        if (cardId != null && order.cardId != null) return order.cardId == cardId
        if (productInstanceId != null) return order.productInstanceId == productInstanceId
        return false
    }
}