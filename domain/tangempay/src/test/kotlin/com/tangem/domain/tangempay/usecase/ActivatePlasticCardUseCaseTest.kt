package com.tangem.domain.tangempay.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CardActivationOrder
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ActivatePlasticCardUseCaseTest {

    private val startOrderUseCase: StartOrderUseCase = mockk()

    private val useCase = ActivatePlasticCardUseCase(startOrderUseCase = startOrderUseCase)

    @BeforeEach
    fun resetMocks() {
        clearMocks(startOrderUseCase)
    }

    @Test
    fun `GIVEN the last digits match WHEN invoked THEN starts an activation order`() = runTest {
        // Arrange
        coEvery { startOrderUseCase(USER_WALLET_ID, ACTIVATION_LAUNCH) } returns RUNNING_ORDER.right()

        // Act
        val result = invokeUseCase()

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, ACTIVATION_LAUNCH) }
    }

    @ParameterizedTest
    @MethodSource("provideSubmitErrorModels")
    fun `GIVEN the submit is rejected WHEN invoked THEN the typed error is returned`(
        model: SubmitErrorModel,
    ) = runTest {
        // Arrange
        coEvery { startOrderUseCase(USER_WALLET_ID, ACTIVATION_LAUNCH) } returns model.error.left()

        // Act
        val result = invokeUseCase()

        // Assert
        assertThat(result).isEqualTo(model.error.left())
    }

    @ParameterizedTest
    @MethodSource("provideMalformedLastDigits")
    fun `GIVEN malformed last digits WHEN invoked THEN nothing is submitted`(lastFourDigits: String) = runTest {
        // Act
        val result = invokeUseCase(lastFourDigits = lastFourDigits)

        // Assert
        assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
        coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
    }

    private suspend fun invokeUseCase(lastFourDigits: String = LAST_FOUR_DIGITS) = useCase(
        userWalletId = USER_WALLET_ID,
        activationOrder = CardActivationOrder(
            productInstanceId = PRODUCT_INSTANCE_ID,
            lastFourDigits = lastFourDigits,
        ),
        idempotencyKey = IDEMPOTENCY_KEY,
    )

    private fun provideSubmitErrorModels() = listOf(
        SubmitErrorModel(
            name = "wrong last digits",
            error = TangemPayApiError.CardActivationInvalidCardData,
        ),
        SubmitErrorModel(
            name = "target card is not physical",
            error = TangemPayApiError.CardActivationCardNotPhysical,
        ),
        SubmitErrorModel(
            name = "target card is already active",
            error = TangemPayApiError.CardActivationCardAlreadyActive,
        ),
        SubmitErrorModel(
            name = "target card is not ready for activation",
            error = TangemPayApiError.CardActivationCardNotReadyForActivation,
        ),
        SubmitErrorModel(
            name = "an activation order already exists",
            error = TangemPayApiError.CardActivationActiveOrderExists,
        ),
        SubmitErrorModel(
            name = "backend unavailable",
            error = TangemPayApiError.ServerUnavailable,
        ),
    )

    private fun provideMalformedLastDigits() = listOf("", "12", "12345", "12a4", " 123")

    internal data class SubmitErrorModel(val name: String, val error: TangemPayApiError) {
        override fun toString(): String = name
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("1234567890ABCDEF")
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val ORDER_ID = "activation-order-1"
        const val LAST_FOUR_DIGITS = "8252"
        const val IDEMPOTENCY_KEY = "6f1c9e2a-0b3d-4c5e-8a7b-9d0e1f2a3b4c"
        val ACTIVATION_LAUNCH = OrderLaunch.Create(
            request = CustomerOrderRequest.CardActivation(
                order = CardActivationOrder(productInstanceId = PRODUCT_INSTANCE_ID, lastFourDigits = LAST_FOUR_DIGITS),
            ),
            idempotencyKey = IDEMPOTENCY_KEY,
        )
        val RUNNING_ORDER = RunningOrder(
            ref = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID),
            state = flowOf(OrderPollingState.Pending),
        )
    }
}