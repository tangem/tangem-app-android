package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.tangempay.TangemPayCard
import com.tangem.domain.models.tangempay.TangemPayCardFrozenState
import com.tangem.domain.models.tangempay.TangemPayCardState
import com.tangem.domain.models.tangempay.TangemPayCardType
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.repository.TangemPayCloseCardRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CloseTangemPayCardUseCaseTest {

    private val closeCardRepository: TangemPayCloseCardRepository = mockk(relaxUnitFun = true)
    private val startOrderUseCase: StartOrderUseCase = mockk()
    private val startPollingUseCase: StartTangemPayOrderPollingUseCase = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()

    private val useCase = CloseTangemPayCardUseCase(
        closeCardRepository = closeCardRepository,
        startOrderUseCase = startOrderUseCase,
        startTangemPayOrderPollingUseCase = startPollingUseCase,
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            closeCardRepository,
            startOrderUseCase,
            startPollingUseCase,
            paymentAccountStatusFetcher,
            tangemPayFeatureToggles,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LegacyPolling {

        @BeforeEach
        fun setUp() {
            every { tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled } returns false
        }

        @ParameterizedTest
        @MethodSource("provideRefusedCloseResults")
        fun `GIVEN closeCard fails or returns CANCELED order WHEN invoke THEN returns Left and skips store, fetch and polling`(
            closeCardResult: Either<TangemPayApiError, TangemPayOrderInfo>,
        ) = runTest {
            // Arrange
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns closeCardResult

            // Act
            val result = useCase(USER_WALLET_ID, CARD)

            // Assert
            assertThat(result.isLeft()).isTrue()
            coVerify(exactly = 0) { closeCardRepository.storeCloseOrderId(any(), any()) }
            coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
            coVerify(exactly = 0) { startPollingUseCase(any(), any(), any()) }
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @ParameterizedTest
        @EnumSource(OrderStatus::class, names = ["PROCESSING", "COMPLETED"])
        fun `GIVEN closeCard returns PROCESSING or COMPLETED order WHEN invoke THEN stores order id, fetches status and starts polling`(
            status: OrderStatus,
        ) = runTest {
            // Arrange
            val order = TangemPayOrderInfo(ORDER_ID, status)
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns order.right()
            coEvery { closeCardRepository.storeCloseOrderId(CARD_ID, ORDER_ID) } returns Unit.right()
            coEvery { paymentAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()
            coEvery { startPollingUseCase(order, USER_WALLET_ID, any()) } returns true

            // Act
            val result = useCase(USER_WALLET_ID, CARD)

            // Assert
            assertThat(result.isRight()).isTrue()
            coVerifyOrder {
                closeCardRepository.storeCloseOrderId(CARD_ID, ORDER_ID)
                paymentAccountStatusFetcher.invoke(USER_WALLET_ID)
                startPollingUseCase(order, USER_WALLET_ID, any())
            }
            coVerify(exactly = 1) { closeCardRepository.storeCloseOrderId(CARD_ID, ORDER_ID) }
            coVerify(exactly = 1) { paymentAccountStatusFetcher.invoke(USER_WALLET_ID) }
            coVerify(exactly = 1) { startPollingUseCase(order, USER_WALLET_ID, any()) }
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @ParameterizedTest
        @ValueSource(booleans = [true, false])
        fun `GIVEN polling ends with completion flag WHEN invoke THEN onOrderEnded receives that flag`(
            isCompleted: Boolean,
        ) = runTest {
            // Arrange
            val order = TangemPayOrderInfo(ORDER_ID, OrderStatus.PROCESSING)
            val orderEndedFlags = mutableListOf<Boolean>()
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns order.right()
            coEvery { closeCardRepository.storeCloseOrderId(CARD_ID, ORDER_ID) } returns Unit.right()
            coEvery { paymentAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()
            coEvery { startPollingUseCase(order, USER_WALLET_ID, any()) } returns isCompleted

            // Act
            useCase(USER_WALLET_ID, CARD, onOrderEnded = { orderEndedFlags += it })

            // Assert
            assertThat(orderEndedFlags).containsExactly(isCompleted)
        }

        @ParameterizedTest
        @MethodSource("provideRefusedCloseResults")
        fun `GIVEN closeCard fails or returns CANCELED order WHEN invoke THEN onOrderEnded is not invoked`(
            closeCardResult: Either<TangemPayApiError, TangemPayOrderInfo>,
        ) = runTest {
            // Arrange
            val orderEndedFlags = mutableListOf<Boolean>()
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns closeCardResult

            // Act
            useCase(USER_WALLET_ID, CARD, onOrderEnded = { orderEndedFlags += it })

            // Assert
            assertThat(orderEndedFlags).isEmpty()
        }

        fun provideRefusedCloseResults() = refusedCloseResults()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderFramework {

        @BeforeEach
        fun setUp() {
            every { tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled } returns true
        }

        @Test
        fun `GIVEN closeCard fails WHEN invoke THEN returns Left without starting an order`() = runTest {
            // Arrange
            val orderEndedFlags = mutableListOf<Boolean>()
            coEvery {
                closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID)
            } returns TangemPayApiError.Unspecified.left()

            // Act
            val result = useCase(
                USER_WALLET_ID,
                CARD,
                onOrderEnded = { orderEndedFlags += it },
            )

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
            assertThat(orderEndedFlags).isEmpty()
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN closeCard returns CANCELED order WHEN invoke THEN passes its status to startOrder and returns its error`() =
            runTest {
                // Arrange
                val orderEndedFlags = mutableListOf<Boolean>()
                val canceledLaunch = CLOSE_LAUNCH.copy(status = TangemPayOrder.Status.CANCELED)
                coEvery {
                    closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID)
                } returns TangemPayOrderInfo(ORDER_ID, OrderStatus.CANCELED).right()
                coEvery {
                    startOrderUseCase(USER_WALLET_ID, canceledLaunch)
                } returns TangemPayApiError.Unspecified.left()

                // Act
                val result = useCase(
                    USER_WALLET_ID,
                    CARD,
                    onOrderEnded = { orderEndedFlags += it },
                )

                // Assert
                assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
                assertThat(orderEndedFlags).isEmpty()
                coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, canceledLaunch) }
            }

        @Test
        fun `GIVEN closeCard returns PROCESSING order WHEN invoke THEN tracks a card close order instead of legacy polling`() =
            runTest {
                // Arrange
                coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
                coEvery { startOrderUseCase(USER_WALLET_ID, CLOSE_LAUNCH) } returns runningOrder(
                    finalState = OrderPollingState.Loaded(order(TangemPayOrder.Status.COMPLETED)),
                ).right()

                // Act
                val result = useCase(USER_WALLET_ID, CARD)

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, CLOSE_LAUNCH) }
                coVerify(exactly = 0) { closeCardRepository.storeCloseOrderId(any(), any()) }
                coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
                coVerify(exactly = 0) { startPollingUseCase(any(), any(), any()) }
            }

        @Test
        fun `GIVEN startOrder fails WHEN invoke THEN returns its error and onOrderEnded is not invoked`() = runTest {
            // Arrange
            val orderEndedFlags = mutableListOf<Boolean>()
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
            coEvery { startOrderUseCase(USER_WALLET_ID, CLOSE_LAUNCH) } returns TangemPayApiError.Unspecified.left()

            // Act
            val result = useCase(
                USER_WALLET_ID,
                CARD,
                onOrderEnded = { orderEndedFlags += it },
            )

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
            assertThat(orderEndedFlags).isEmpty()
        }

        @ParameterizedTest
        @MethodSource("provideOrderEndedModels")
        fun `GIVEN order reaches a terminal state WHEN invoke THEN onOrderEnded receives whether it completed`(
            model: OrderEndedModel,
        ) = runTest {
            // Arrange
            val orderEndedFlags = mutableListOf<Boolean>()
            coEvery { closeCardRepository.closeCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
            coEvery { startOrderUseCase(USER_WALLET_ID, CLOSE_LAUNCH) } returns runningOrder(model.finalState).right()

            // Act
            useCase(USER_WALLET_ID, CARD, onOrderEnded = { orderEndedFlags += it })

            // Assert
            assertThat(orderEndedFlags).containsExactly(model.expectedIsCompleted)
        }

        fun provideOrderEndedModels() = listOf(
            OrderEndedModel(
                finalState = OrderPollingState.Loaded(order(TangemPayOrder.Status.COMPLETED)),
                expectedIsCompleted = true,
            ),
            OrderEndedModel(
                finalState = OrderPollingState.Loaded(order(TangemPayOrder.Status.CANCELED)),
                expectedIsCompleted = false,
            ),
            OrderEndedModel(finalState = OrderPollingState.NotFound, expectedIsCompleted = false),
            OrderEndedModel(finalState = OrderPollingState.Stopped, expectedIsCompleted = false),
        )
    }

    private fun refusedCloseResults(): List<Either<TangemPayApiError, TangemPayOrderInfo>> = listOf(
        TangemPayApiError.Unspecified.left(),
        TangemPayOrderInfo(ORDER_ID, OrderStatus.CANCELED).right(),
    )

    internal data class OrderEndedModel(
        val finalState: OrderPollingState,
        val expectedIsCompleted: Boolean,
    )

    private fun runningOrder(finalState: OrderPollingState) = RunningOrder(
        ref = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID),
        state = flowOf(OrderPollingState.Pending, finalState),
    )

    private fun order(status: TangemPayOrder.Status) = TangemPayOrder(
        id = ORDER_ID,
        status = status,
        step = OrderStep.UNKNOWN,
        details = OrderDetails.CardClose(productInstanceId = PRODUCT_INSTANCE_ID),
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("aabbcc112233")
        const val CARD_ID = "card-test-id"
        const val PRODUCT_INSTANCE_ID = "pi-1"
        const val ORDER_ID = "order-test-1"
        val CARD = TangemPayCard(
            id = CARD_ID,
            productInstanceId = PRODUCT_INSTANCE_ID,
            cardStatus = TangemPayCard.Status.ACTIVE,
            hasPinCode = true,
            displayName = null,
            limit = null,
            frozenState = TangemPayCardFrozenState.Unfrozen,
            lastDigits = "1234",
            images = emptyList(),
            state = TangemPayCardState.Active,
            embossName = null,
            cardType = TangemPayCardType.VIRTUAL,
        )
        val ORDER_INFO = TangemPayOrderInfo(ORDER_ID, OrderStatus.PROCESSING)
        val CLOSE_LAUNCH = OrderLaunch.Track(
            orderId = ORDER_ID,
            status = TangemPayOrder.Status.PROCESSING,
            details = OrderDetails.CardClose(productInstanceId = PRODUCT_INSTANCE_ID),
        )
    }
}