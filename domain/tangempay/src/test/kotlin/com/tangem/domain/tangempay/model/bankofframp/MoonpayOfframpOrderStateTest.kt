package com.tangem.domain.tangempay.model.bankofframp

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoonpayOfframpOrderStateTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN MoonPay order WHEN toMoonpayOfframpState THEN state read from status, step, address and error`(
        model: StateModel,
    ) {
        // Arrange
        val order = TangemPayOrder(
            id = ORDER_ID,
            status = model.status,
            step = model.step,
            details = OrderDetails.BankOfframpMoonpay(
                productInstanceId = PRODUCT_INSTANCE_ID,
                bankAccountId = null,
                depositAddress = model.depositAddress,
            ),
            errorCode = model.errorCode,
        )

        // Act
        val actual = order.toMoonpayOfframpState()

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN order of another type WHEN toMoonpayOfframpState THEN no MoonPay state`() {
        // Arrange
        val order = TangemPayOrder(
            id = ORDER_ID,
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.AWAITING_TRANSFER,
            details = OrderDetails.CardFreeze(productInstanceId = PRODUCT_INSTANCE_ID),
        )

        // Act
        val actual = order.toMoonpayOfframpState()

        // Assert
        assertThat(actual).isNull()
    }

    internal data class StateModel(
        val name: String,
        val status: TangemPayOrder.Status,
        val step: OrderStep,
        val depositAddress: String? = null,
        val errorCode: String? = null,
        val expected: MoonpayOfframpOrderState,
    ) {
        override fun toString(): String = name
    }

    private fun provideTestModels() = listOf(
        StateModel(
            name = "new order",
            status = TangemPayOrder.Status.NEW,
            step = OrderStep.UNKNOWN,
            expected = MoonpayOfframpOrderState.Processing(OrderStep.UNKNOWN),
        ),
        StateModel(
            name = "eligibility check",
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.ELIGIBILITY_CHECK,
            expected = MoonpayOfframpOrderState.Processing(OrderStep.ELIGIBILITY_CHECK),
        ),
        StateModel(
            name = "bank account registration",
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.BANK_ACCOUNT_REGISTRATION,
            expected = MoonpayOfframpOrderState.Processing(OrderStep.BANK_ACCOUNT_REGISTRATION),
        ),
        StateModel(
            name = "route issue with an address already set",
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.ROUTE_ISSUE,
            depositAddress = DEPOSIT_ADDRESS,
            expected = MoonpayOfframpOrderState.Processing(OrderStep.ROUTE_ISSUE),
        ),
        StateModel(
            name = "awaiting transfer with an address",
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.AWAITING_TRANSFER,
            depositAddress = DEPOSIT_ADDRESS,
            expected = MoonpayOfframpOrderState.AwaitingTransfer(depositAddress = DEPOSIT_ADDRESS),
        ),
        StateModel(
            name = "awaiting transfer without an address",
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.AWAITING_TRANSFER,
            expected = MoonpayOfframpOrderState.Processing(OrderStep.AWAITING_TRANSFER),
        ),
        StateModel(
            name = "unknown status awaiting transfer",
            status = TangemPayOrder.Status.UNKNOWN,
            step = OrderStep.AWAITING_TRANSFER,
            depositAddress = DEPOSIT_ADDRESS,
            expected = MoonpayOfframpOrderState.AwaitingTransfer(depositAddress = DEPOSIT_ADDRESS),
        ),
        StateModel(
            name = "completed",
            status = TangemPayOrder.Status.COMPLETED,
            step = OrderStep.UNKNOWN,
            depositAddress = DEPOSIT_ADDRESS,
            expected = MoonpayOfframpOrderState.Completed,
        ),
        StateModel(
            name = "canceled without an error code",
            status = TangemPayOrder.Status.CANCELED,
            step = OrderStep.UNKNOWN,
            depositAddress = DEPOSIT_ADDRESS,
            expected = MoonpayOfframpOrderState.Canceled,
        ),
        StateModel(
            name = "canceled with the unknown error code",
            status = TangemPayOrder.Status.CANCELED,
            step = OrderStep.UNKNOWN,
            errorCode = "UNKNOWN",
            expected = MoonpayOfframpOrderState.Failed,
        ),
        StateModel(
            name = "canceled with another error code",
            status = TangemPayOrder.Status.CANCELED,
            step = OrderStep.UNKNOWN,
            errorCode = "ROUTE_REJECTED",
            expected = MoonpayOfframpOrderState.Failed,
        ),
    )

    private companion object {
        const val ORDER_ID = "bb4c346e-3ec3-4d4d-ac2d-09c617972725"
        const val PRODUCT_INSTANCE_ID = "123e4567-e89b-12d3-a456-426614174000"
        const val DEPOSIT_ADDRESS = "0x1234567890abcdef1234567890abcdef12345678"
    }
}