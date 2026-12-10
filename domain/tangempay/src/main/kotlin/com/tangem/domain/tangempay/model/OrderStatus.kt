package com.tangem.domain.tangempay.model

@Deprecated("Replaced by the order framework: com.tangem.domain.tangempay.order")
enum class OrderStatus {
    NEW,
    PROCESSING,
    COMPLETED,
    CANCELED,
    ;

    /** An order is active while it is still being processed (NEW or PROCESSING). */
    val isActive: Boolean get() = activeStatuses.contains(this)

    /** Terminal statuses (COMPLETED or CANCELED) — used to invalidate the local order hint. */
    val isTerminal: Boolean get() = terminalStatuses.contains(this)

    companion object {
        /** Statuses of an in-flight order (still being processed). */
        val activeStatuses: Set<OrderStatus> = setOf(NEW, PROCESSING)

        /** Statuses of a finished order — no further state changes are expected. */
        val terminalStatuses: Set<OrderStatus> = setOf(COMPLETED, CANCELED)
    }
}

@Deprecated("Use TangemPayOrder.Status")
fun OrderStatus.toTangemPayOrderStatus(): TangemPayOrder.Status = when (this) {
    OrderStatus.NEW -> TangemPayOrder.Status.NEW
    OrderStatus.PROCESSING -> TangemPayOrder.Status.PROCESSING
    OrderStatus.COMPLETED -> TangemPayOrder.Status.COMPLETED
    OrderStatus.CANCELED -> TangemPayOrder.Status.CANCELED
}