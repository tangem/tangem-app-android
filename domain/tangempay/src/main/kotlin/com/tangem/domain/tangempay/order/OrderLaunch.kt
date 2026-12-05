package com.tangem.domain.tangempay.order

import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.TangemPayOrder

sealed interface OrderLaunch {

    data class Create(
        val request: CustomerOrderRequest,
        val idempotencyKey: String,
    ) : OrderLaunch

    data class Track(
        val orderId: String,
        val status: TangemPayOrder.Status,
        val details: OrderDetails? = null,
    ) : OrderLaunch
}