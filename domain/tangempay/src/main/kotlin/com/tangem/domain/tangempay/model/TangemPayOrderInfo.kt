package com.tangem.domain.tangempay.model

@Deprecated("Replaced by the order framework: com.tangem.domain.tangempay.order")
data class TangemPayOrderInfo(
    val orderId: String,
    val orderStatus: OrderStatus,
    val orderStep: OrderStep = OrderStep.UNKNOWN,
    val orderType: OrderType = OrderType.UNKNOWN,
    val productInstanceId: String? = null,
) {
    companion object {
        fun fromOrder(order: Order) = TangemPayOrderInfo(
            orderId = order.id,
            orderStatus = order.status,
            orderStep = order.step,
            orderType = order.type,
            productInstanceId = order.productInstanceId,
        )
    }
}