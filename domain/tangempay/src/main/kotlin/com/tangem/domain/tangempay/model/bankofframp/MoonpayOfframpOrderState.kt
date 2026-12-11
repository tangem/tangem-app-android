package com.tangem.domain.tangempay.model.bankofframp

import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder

sealed interface MoonpayOfframpOrderState {
    data class Processing(val step: OrderStep) : MoonpayOfframpOrderState
    data class AwaitingTransfer(val depositAddress: String) : MoonpayOfframpOrderState
    data object Completed : MoonpayOfframpOrderState
    data object Canceled : MoonpayOfframpOrderState
    data object Failed : MoonpayOfframpOrderState
}

fun TangemPayOrder.toMoonpayOfframpState(): MoonpayOfframpOrderState? {
    val details = details as? OrderDetails.BankOfframpMoonpay ?: return null
    return when (status) {
        TangemPayOrder.Status.COMPLETED -> MoonpayOfframpOrderState.Completed
        TangemPayOrder.Status.CANCELED -> if (errorCode == null) {
            MoonpayOfframpOrderState.Canceled
        } else {
            MoonpayOfframpOrderState.Failed
        }
        TangemPayOrder.Status.NEW,
        TangemPayOrder.Status.PROCESSING,
        TangemPayOrder.Status.UNKNOWN,
        -> {
            val depositAddress = details.depositAddress
            if (step == OrderStep.AWAITING_TRANSFER && depositAddress != null) {
                MoonpayOfframpOrderState.AwaitingTransfer(depositAddress = depositAddress)
            } else {
                MoonpayOfframpOrderState.Processing(step = step)
            }
        }
    }
}