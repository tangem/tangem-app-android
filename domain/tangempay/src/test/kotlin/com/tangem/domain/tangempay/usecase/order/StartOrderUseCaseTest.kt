package com.tangem.domain.tangempay.usecase.order

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class StartOrderUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val orderPoller: OrderPoller = mockk()

    private val useCase = StartOrderUseCase(
        orderRepository = orderRepository,
        orderPoller = orderPoller,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository, orderPoller)
        every { orderPoller.startPolling(any(), any()) } returns flowOf(OrderPollingState.Pending)
    }

    @Test
    fun `GIVEN create launch WHEN invoke THEN creates and polls the order`() = runTest {
        // Arrange
        coEvery {
            orderRepository.createOrder(USER_WALLET_ID, CREATE_REQUEST, IDEMPOTENCY_KEY)
        } returns createdOrder().right()
        val expected = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID)

        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Create(
                request = CREATE_REQUEST,
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
        )

        // Assert
        assertThat(result.getOrNull()?.ref).isEqualTo(expected)
        verify(exactly = 1) { orderPoller.startPolling(expected, createdOrder()) }
    }

    @Test
    fun `GIVEN create fails WHEN invoke THEN returns the error without polling`() = runTest {
        // Arrange
        coEvery {
            orderRepository.createOrder(USER_WALLET_ID, CREATE_REQUEST, IDEMPOTENCY_KEY)
        } returns TangemPayApiError.Unspecified.left()

        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Create(
                request = CREATE_REQUEST,
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.Unspecified)
        verify(exactly = 0) { orderPoller.startPolling(any(), any()) }
    }

    @ParameterizedTest
    @EnumSource(TangemPayOrder.Status::class, mode = EnumSource.Mode.EXCLUDE, names = ["CANCELED"])
    fun `GIVEN track launch with details WHEN invoke THEN polls with a snapshot of the launched status without creating`(
        status: TangemPayOrder.Status,
    ) = runTest {
        // Arrange
        val details = OrderDetails.CardFreeze(productInstanceId = "pi-1")
        val expectedRef = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID)
        val expectedSnapshot = TangemPayOrder(
            id = ORDER_ID,
            status = status,
            step = OrderStep.UNKNOWN,
            details = details,
        )

        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Track(orderId = ORDER_ID, status = status, details = details),
        )

        // Assert
        assertThat(result.getOrNull()?.ref).isEqualTo(expectedRef)
        coVerify(exactly = 0) { orderRepository.createOrder(any(), any(), any()) }
        verify(exactly = 1) { orderPoller.startPolling(expectedRef, expectedSnapshot) }
    }

    @Test
    fun `GIVEN track launch without details WHEN invoke THEN polls with a snapshot of unknown details`() = runTest {
        // Arrange
        val expectedRef = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID)
        val expectedSnapshot = TangemPayOrder(
            id = ORDER_ID,
            status = TangemPayOrder.Status.PROCESSING,
            step = OrderStep.UNKNOWN,
            details = OrderDetails.Unknown,
        )

        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Track(orderId = ORDER_ID, status = TangemPayOrder.Status.PROCESSING, details = null),
        )

        // Assert
        assertThat(result.getOrNull()?.ref).isEqualTo(expectedRef)
        verify(exactly = 1) { orderPoller.startPolling(expectedRef, expectedSnapshot) }
    }

    @Test
    fun `GIVEN track launch of a canceled order WHEN invoke THEN returns Unspecified without polling`() = runTest {
        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Track(
                orderId = ORDER_ID,
                status = TangemPayOrder.Status.CANCELED,
                details = OrderDetails.CardClose(productInstanceId = "pi-1"),
            ),
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.Unspecified)
        verify(exactly = 0) { orderPoller.startPolling(any(), any()) }
    }

    @Test
    fun `GIVEN create returns a canceled order WHEN invoke THEN returns Unspecified without polling`() = runTest {
        // Arrange
        coEvery {
            orderRepository.createOrder(USER_WALLET_ID, CREATE_REQUEST, IDEMPOTENCY_KEY)
        } returns createdOrder(status = TangemPayOrder.Status.CANCELED).right()

        // Act
        val result = useCase(
            userWalletId = USER_WALLET_ID,
            launch = OrderLaunch.Create(
                request = CREATE_REQUEST,
                idempotencyKey = IDEMPOTENCY_KEY,
            ),
        )

        // Assert
        assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.Unspecified)
        verify(exactly = 0) { orderPoller.startPolling(any(), any()) }
    }

    private fun createdOrder(status: TangemPayOrder.Status = TangemPayOrder.Status.NEW) = TangemPayOrder(
        id = ORDER_ID,
        status = status,
        step = OrderStep.UNKNOWN,
        details = OrderDetails.Unknown,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("aabbcc")
        const val ORDER_ID = "order-1"
        const val IDEMPOTENCY_KEY = "key-1"
        val CREATE_REQUEST: CustomerOrderRequest = CustomerOrderRequest.CardIssue(
            type = OrderType.CARD_ISSUE_VIRTUAL_RAIN,
            specificationName = "SP_1",
        )
    }
}