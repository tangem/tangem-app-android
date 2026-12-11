package com.tangem.domain.tangempay.usecase.order

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CancelOrderUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val startOrderUseCase: StartOrderUseCase = mockk()

    private val useCase = CancelOrderUseCase(
        orderRepository = orderRepository,
        startOrderUseCase = startOrderUseCase,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository, startOrderUseCase)
    }

    @Test
    fun `GIVEN cancelOrder fails WHEN invoke THEN returns Left without tracking the order`() = runTest {
        // Arrange
        coEvery { orderRepository.cancelOrder(USER_WALLET_ID, ORDER_ID) } returns TangemPayApiError.Unspecified.left()

        // Act
        val result = useCase(USER_WALLET_ID, ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
        coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN order ends in a terminal state WHEN invoke THEN result depends on whether it was canceled`(
        model: TerminalStateModel,
    ) = runTest {
        // Arrange
        coEvery { orderRepository.cancelOrder(USER_WALLET_ID, ORDER_ID) } returns Unit.right()
        coEvery { startOrderUseCase(USER_WALLET_ID, TRACK_LAUNCH) } returns runningOrder(model.terminalState).right()

        // Act
        val result = useCase(USER_WALLET_ID, ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN cancelOrder succeeds WHEN invoke THEN tracks the PROCESSING order until it is terminal`() = runTest {
        // Arrange
        val emittedStates = mutableListOf<OrderPollingState>()
        coEvery { orderRepository.cancelOrder(USER_WALLET_ID, ORDER_ID) } returns Unit.right()
        coEvery { startOrderUseCase(USER_WALLET_ID, TRACK_LAUNCH) } returns RunningOrder(
            ref = ORDER_REF,
            state = flow {
                listOf(OrderPollingState.Pending, CANCELED_STATE).forEach { state ->
                    emittedStates += state
                    emit(state)
                }
            },
        ).right()

        // Act
        val result = useCase(USER_WALLET_ID, ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(Unit.right())
        assertThat(emittedStates).containsExactly(OrderPollingState.Pending, CANCELED_STATE).inOrder()
        coVerifyOrder {
            orderRepository.cancelOrder(USER_WALLET_ID, ORDER_ID)
            startOrderUseCase(USER_WALLET_ID, TRACK_LAUNCH)
        }
    }

    @Test
    fun `GIVEN tracking fails to start WHEN invoke THEN returns its error`() = runTest {
        // Arrange
        coEvery { orderRepository.cancelOrder(USER_WALLET_ID, ORDER_ID) } returns Unit.right()
        coEvery { startOrderUseCase(USER_WALLET_ID, TRACK_LAUNCH) } returns TangemPayApiError.Unspecified.left()

        // Act
        val result = useCase(USER_WALLET_ID, ORDER_ID)

        // Assert
        assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
    }

    private fun provideTestModels() = listOf(
        TerminalStateModel(terminalState = CANCELED_STATE, expected = Unit.right()),
        TerminalStateModel(terminalState = OrderPollingState.NotFound, expected = Unit.right()),
        TerminalStateModel(
            terminalState = loadedState(TangemPayOrder.Status.COMPLETED),
            expected = TangemPayApiError.OrderCancelFailed.left(),
        ),
        TerminalStateModel(
            terminalState = OrderPollingState.Stopped,
            expected = TangemPayApiError.OrderCancelFailed.left(),
        ),
    )

    private fun runningOrder(terminalState: OrderPollingState) = RunningOrder(
        ref = ORDER_REF,
        state = flowOf(OrderPollingState.Pending, terminalState),
    )

    internal data class TerminalStateModel(
        val terminalState: OrderPollingState,
        val expected: Either<TangemPayApiError, Unit>,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val ORDER_ID = "order-1"
        val TRACK_LAUNCH = OrderLaunch.Track(orderId = ORDER_ID, status = TangemPayOrder.Status.PROCESSING)
        val ORDER_REF = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID)
        val CANCELED_STATE = loadedState(TangemPayOrder.Status.CANCELED)

        fun loadedState(status: TangemPayOrder.Status) = OrderPollingState.Loaded(
            TangemPayOrder(
                id = ORDER_ID,
                status = status,
                step = OrderStep.UNKNOWN,
                details = OrderDetails.Unknown,
            ),
        )
    }
}