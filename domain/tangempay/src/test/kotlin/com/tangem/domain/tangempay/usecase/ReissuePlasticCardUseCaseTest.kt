package com.tangem.domain.tangempay.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.model.ShippingAddress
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
internal class ReissuePlasticCardUseCaseTest {

    private val startOrderUseCase: StartOrderUseCase = mockk()
    private val useCase = ReissuePlasticCardUseCase(startOrderUseCase = startOrderUseCase)

    @BeforeEach
    fun resetMocks() {
        clearMocks(startOrderUseCase)
    }

    @Test
    fun `GIVEN a reissue request WHEN invoked THEN starts a reissue order`() = runTest {
        // Arrange
        coEvery { startOrderUseCase(USER_WALLET_ID, reissueLaunch) } returns RUNNING_ORDER.right()

        // Act
        val result = invokeUseCase()

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, reissueLaunch) }
    }

    @ParameterizedTest
    @MethodSource("backendErrors")
    fun `GIVEN the backend rejects the order WHEN invoked THEN the error is propagated`(
        error: TangemPayApiError,
    ) = runTest {
        // Arrange
        coEvery { startOrderUseCase(USER_WALLET_ID, reissueLaunch) } returns error.left()

        // Act
        val result = invokeUseCase()

        // Assert
        assertThat(result).isEqualTo(error.left())
    }

    private fun backendErrors() = listOf(
        TangemPayApiError.CardReissuePlasticActiveOrderExists,
        TangemPayApiError.CardReissuePlasticInsufficientBalance,
        TangemPayApiError.ServerUnavailable,
    )

    private suspend fun invokeUseCase() = useCase(
        userWalletId = USER_WALLET_ID,
        sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
        sourceCardId = SOURCE_CARD_ID,
        plasticCardOrder = plasticCardOrder(),
        idempotencyKey = IDEMPOTENCY_KEY,
    )

    private fun plasticCardOrder() = PlasticCardOrder(
        embossName = "JOHNNY SILVERHAND",
        shippingAddress = ShippingAddress(
            firstName = "Johnny",
            lastName = "Silverhand",
            region = "California",
            city = "Night City",
            line1 = "Crescent st. 24",
            line2 = "Apt. 56",
            postalCode = "90210",
            phone = "+12345678901",
        ),
    )

    private val reissueLaunch
        get() = OrderLaunch.Create(
            request = CustomerOrderRequest.PlasticCardReissue(
                sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                order = plasticCardOrder(),
            ),
            idempotencyKey = IDEMPOTENCY_KEY,
        )

    private companion object {
        val USER_WALLET_ID = UserWalletId("1234567890ABCDEF")
        const val SOURCE_PRODUCT_INSTANCE_ID = "pi_source_0001"
        const val SOURCE_CARD_ID = "card_source_0001"
        const val IDEMPOTENCY_KEY = "6f1c9e2a-0b3d-4c5e-8a7b-9d0e1f2a3b4d"
        val RUNNING_ORDER = RunningOrder(
            ref = OrderRef(userWalletId = USER_WALLET_ID, id = "created"),
            state = flowOf(OrderPollingState.Pending),
        )
    }
}