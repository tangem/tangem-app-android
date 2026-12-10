package com.tangem.domain.tangempay.model

/**
 * Domain model for a TangemPay order returned by `GET /v1/order` (findOrders) or `GET /v1/order/{id}`.
 *
 * Each order carries enough context to be matched to the originating card / product instance
 * for card-scoped flows.
 *
 * @property id backend order identifier.
 * @property type order type; unknown values resolve to [OrderType.UNKNOWN].
 * @property status current order status.
 * @property step optional per-status step indicator (KYC / Rain / Issue / Fee / Activation / …).
 * @property stepChangeCode optional code accompanying step transitions.
 * @property productInstanceId set for card-scoped orders; for a reissue order this is the replacement card.
 * @property sourceProductInstanceId set for reissue orders — the card being replaced.
 * @property paymentAccountId set for card-scoped and payment-account-level orders.
 * @property cardId set for card-scoped orders that are filtered by card.
 * @property toTariffPlanId target tariff plan id for [OrderType.TARIFF_PLAN_TRANSITION] orders.
 * @property withdrawTxHash present for completed [OrderType.WITHDRAW] orders.
 * @property updatedAt ISO-8601 timestamp used to pick the most recent matching order.
 */
@Deprecated("Replaced by the order framework: com.tangem.domain.tangempay.order")
data class Order(
    val id: String,
    val customerId: String?,
    val type: OrderType,
    val status: OrderStatus,
    val step: OrderStep,
    val stepChangeCode: Int?,
    val productInstanceId: String?,
    val paymentAccountId: String?,
    val cardId: String?,
    val toTariffPlanId: String?,
    val withdrawTxHash: String?,
    val createdAt: String?,
    val updatedAt: String?,
    val sourceProductInstanceId: String? = null,
) {
    /** True when the order belongs to a specific card/product instance (vs payment-account-level). */
    val isCardScoped: Boolean get() = productInstanceId != null

    /** True when the order is still in flight. */
    val isActive: Boolean get() = status.isActive
}