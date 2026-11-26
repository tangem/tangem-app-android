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
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.repository.TangemPayReissueCardRepository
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
import org.junit.jupiter.params.provider.MethodSource

internal class ReissueTangemPayCardUseCaseTest {

    private val reissueCardRepository: TangemPayReissueCardRepository = mockk(relaxUnitFun = true)
    private val startOrderUseCase: StartOrderUseCase = mockk()
    private val startPollingUseCase: StartTangemPayOrderPollingUseCase = mockk()
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()

    private val useCase = ReissueTangemPayCardUseCase(
        reissueCardRepository = reissueCardRepository,
        startOrderUseCase = startOrderUseCase,
        startTangemPayOrderPollingUseCase = startPollingUseCase,
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            reissueCardRepository,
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
        @MethodSource("provideRefusedReissueResults")
        fun `GIVEN reissueCard fails or returns CANCELED order WHEN invoke THEN returns Left and skips store, fetch and polling`(
            reissueResult: Either<TangemPayApiError, TangemPayOrderInfo>,
        ) = runTest {
            // Arrange
            coEvery { reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID) } returns reissueResult

            // Act
            val result = useCase(USER_WALLET_ID, CARD)

            // Assert
            assertThat(result.isLeft()).isTrue()
            coVerify(exactly = 0) { reissueCardRepository.storeReissueOrderId(any(), any()) }
            coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
            coVerify(exactly = 0) { startPollingUseCase(any(), any(), any()) }
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN reissueCard returns PROCESSING order WHEN invoke THEN stores order id, fetches status and starts polling`() =
            runTest {
                // Arrange
                coEvery { reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
                coEvery { reissueCardRepository.storeReissueOrderId(CARD_ID, ORDER_ID) } returns Unit.right()
                coEvery { paymentAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()
                coEvery { startPollingUseCase(ORDER_INFO, USER_WALLET_ID, any()) } returns true

                // Act
                val result = useCase(USER_WALLET_ID, CARD)

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerifyOrder {
                    reissueCardRepository.storeReissueOrderId(CARD_ID, ORDER_ID)
                    paymentAccountStatusFetcher.invoke(USER_WALLET_ID)
                    startPollingUseCase(ORDER_INFO, USER_WALLET_ID, any())
                }
                coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
            }

        fun provideRefusedReissueResults() = refusedReissueResults()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderFramework {

        @BeforeEach
        fun setUp() {
            every { tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled } returns true
        }

        @Test
        fun `GIVEN reissueCard fails WHEN invoke THEN returns Left without starting an order`() = runTest {
            // Arrange
            coEvery {
                reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID)
            } returns TangemPayApiError.Unspecified.left()

            // Act
            val result = useCase(USER_WALLET_ID, CARD)

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN reissueCard returns CANCELED order WHEN invoke THEN passes its status to startOrder and returns its error`() =
            runTest {
                // Arrange
                val canceledLaunch = REISSUE_LAUNCH.copy(status = TangemPayOrder.Status.CANCELED)
                coEvery {
                    reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID)
                } returns TangemPayOrderInfo(ORDER_ID, OrderStatus.CANCELED).right()
                coEvery {
                    startOrderUseCase(USER_WALLET_ID, canceledLaunch)
                } returns TangemPayApiError.Unspecified.left()

                // Act
                val result = useCase(USER_WALLET_ID, CARD)

                // Assert
                assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
                coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, canceledLaunch) }
            }

        @Test
        fun `GIVEN reissueCard returns PROCESSING order WHEN invoke THEN tracks a reissue order instead of legacy polling`() =
            runTest {
                // Arrange
                coEvery { reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
                coEvery { startOrderUseCase(USER_WALLET_ID, REISSUE_LAUNCH) } returns RUNNING_ORDER.right()

                // Act
                val result = useCase(USER_WALLET_ID, CARD)

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, REISSUE_LAUNCH) }
                coVerify(exactly = 0) { reissueCardRepository.storeReissueOrderId(any(), any()) }
                coVerify(exactly = 0) { paymentAccountStatusFetcher.invoke(any<UserWalletId>()) }
                coVerify(exactly = 0) { startPollingUseCase(any(), any(), any()) }
            }

        @Test
        fun `GIVEN startOrder fails WHEN invoke THEN returns its error`() = runTest {
            // Arrange
            coEvery { reissueCardRepository.reissueCard(USER_WALLET_ID, CARD_ID) } returns ORDER_INFO.right()
            coEvery {
                startOrderUseCase(USER_WALLET_ID, REISSUE_LAUNCH)
            } returns TangemPayApiError.Unspecified.left()

            // Act
            val result = useCase(USER_WALLET_ID, CARD)

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.Unspecified.left())
        }
    }

    private fun refusedReissueResults(): List<Either<TangemPayApiError, TangemPayOrderInfo>> = listOf(
        TangemPayApiError.Unspecified.left(),
        TangemPayOrderInfo(ORDER_ID, OrderStatus.CANCELED).right(),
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
        val REISSUE_LAUNCH = OrderLaunch.Track(
            orderId = ORDER_ID,
            status = TangemPayOrder.Status.PROCESSING,
            details = OrderDetails.CardReissueVirtual(productInstanceId = PRODUCT_INSTANCE_ID),
        )
        val ORDER_REF = OrderRef(userWalletId = USER_WALLET_ID, id = ORDER_ID)
        val RUNNING_ORDER = RunningOrder(ref = ORDER_REF, state = flowOf(OrderPollingState.Pending))
    }
}