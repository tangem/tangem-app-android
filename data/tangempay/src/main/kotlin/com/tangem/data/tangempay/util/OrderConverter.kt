package com.tangem.data.tangempay.util

import com.tangem.spend.datasource.tangempay.models.response.OrderResponse
import com.tangem.domain.tangempay.model.Order
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.utils.converter.Converter

/** Maps a wire `OrderResponse.Result` into the domain [Order] model. */
@Deprecated("Use TangemPayOrderConverter")
internal object OrderConverter : Converter<OrderResponse.Result, Order> {

    override fun convert(value: OrderResponse.Result): Order {
        val status = OrderStatusConverter.convert(value.status)
        val type = OrderType.fromString(value.type ?: value.data.type)
        return Order(
            id = value.id,
            customerId = value.customerId,
            type = type,
            status = status,
            step = OrderStep.fromString(value.step),
            stepChangeCode = value.stepChangeCode,
            productInstanceId = value.data.productInstanceId,
            paymentAccountId = value.data.paymentAccountId,
            cardId = null, // Card id not in v1 response shape; resolved via productInstanceId.
            toTariffPlanId = value.data.targetTariffPlanId,
            withdrawTxHash = value.data.transactionHash?.ifEmpty { null },
            createdAt = value.createdAt,
            updatedAt = value.updatedAt,
            sourceProductInstanceId = value.data.sourceProductInstanceId,
        )
    }
}