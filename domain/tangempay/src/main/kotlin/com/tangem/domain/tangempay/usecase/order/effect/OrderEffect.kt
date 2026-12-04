package com.tangem.domain.tangempay.usecase.order.effect

import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.tangempay.model.OrderDetails

internal fun interface OrderEffect {
    fun apply(value: PaymentAccountStatusValue, orders: List<OrderDetails>): PaymentAccountStatusValue
}