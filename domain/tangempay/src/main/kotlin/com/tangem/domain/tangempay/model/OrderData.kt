package com.tangem.domain.tangempay.model

@Deprecated("Replaced by the order framework: com.tangem.domain.tangempay.order")
data class OrderData(
    val customerId: String,
    val status: OrderStatus,
    val withdrawTxHash: String?,
)