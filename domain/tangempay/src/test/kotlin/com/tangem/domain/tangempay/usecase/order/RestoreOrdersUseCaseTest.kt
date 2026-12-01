package com.tangem.domain.tangempay.usecase.order

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.order.OrderPoller
import com.tangem.domain.tangempay.order.OrdersStore
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.test.core.ProvideTestModels
import io.mockk.Runs
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class RestoreOrdersUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val ordersStore: OrdersStore = mockk()
    private val orderPoller: OrderPoller = mockk()
    private val onboardingRepository: OnboardingRepository = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()

    private val useCase = RestoreOrdersUseCase(
        orderRepository = orderRepository,
        ordersStore = ordersStore,
        orderPoller = orderPoller,
        onboardingRepository = onboardingRepository,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository, ordersStore, orderPoller, onboardingRepository, tangemPayFeatureToggles)
        every { tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled } returns false
        every { tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled } returns false
        coEvery { onboardingRepository.isTangemPayInitialDataProduced(USER_WALLET_ID) } returns true
        coEvery { ordersStore.getAll(USER_WALLET_ID) } returns emptyList()
        coEvery { ordersStore.save(any()) } just Runs
        every { orderPoller.launchPolling(any(), any()) } just Runs
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns emptyList<TangemPayOrder>().right()
    }

    @Test
    fun `GIVEN no tangem pay data WHEN invoke THEN nothing is restored`() = runTest {
        // Arrange
        coEvery { onboardingRepository.isTangemPayInitialDataProduced(USER_WALLET_ID) } returns false

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 0) { ordersStore.getAll(any()) }
        coVerify(exactly = 0) { orderRepository.findOrders(any(), any(), any()) }
        verify(exactly = 0) { orderPoller.launchPolling(any(), any()) }
    }

    @Test
    fun `GIVEN stored orders WHEN invoke THEN each stored order is polled`() = runTest {
        // Arrange
        coEvery { ordersStore.getAll(USER_WALLET_ID) } returns listOf(STORED_ORDER)

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        verify(exactly = 1) { orderPoller.launchPolling(STORED_ORDER, null) }
        coVerify(exactly = 0) { ordersStore.save(any()) }
    }

    @Test
    fun `GIVEN active backend order not stored WHEN invoke THEN it is saved and polled from its snapshot`() = runTest {
        // Arrange
        val backendOrder = OrderRef(userWalletId = USER_WALLET_ID, id = "backend-order")
        val backendSnapshot = order(backendOrder.id)
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns listOf(backendSnapshot).right()

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerifyOrder {
            ordersStore.save(backendOrder)
            orderPoller.launchPolling(backendOrder, backendSnapshot)
        }
    }

    @Test
    fun `GIVEN active backend order already stored WHEN invoke THEN it is polled once and not saved again`() =
        runTest {
            // Arrange
            coEvery { ordersStore.getAll(USER_WALLET_ID) } returns listOf(STORED_ORDER)
            coEvery { orderRepository.findOrders(any(), any(), any()) } returns listOf(order(STORED_ORDER.id)).right()

            // Act
            useCase(USER_WALLET_ID)

            // Assert
            verify(exactly = 1) { orderPoller.launchPolling(STORED_ORDER, null) }
            coVerify(exactly = 0) { ordersStore.save(any()) }
        }

    @ParameterizedTest
    @MethodSource("provideRequestedTypesModels")
    fun `GIVEN order framework toggles WHEN invoke THEN active orders of supported types are requested`(
        model: RequestedTypesModel,
    ) = runTest {
        // Arrange
        every {
            tangemPayFeatureToggles.isCardCloseReissueOrderFrameworkEnabled
        } returns model.isCardCloseReissueEnabled
        every { tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled } returns model.isPlasticEnabled

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 1) {
            orderRepository.findOrders(
                userWalletId = USER_WALLET_ID,
                types = model.expectedTypes,
                statuses = setOf(TangemPayOrder.Status.NEW, TangemPayOrder.Status.PROCESSING),
            )
        }
    }

    @Test
    fun `GIVEN backend fails twice WHEN invoke THEN stored orders are polled at once and backend is retried`() =
        runTest {
            // Arrange
            val backendOrder = OrderRef(userWalletId = USER_WALLET_ID, id = "backend-order")
            val backendSnapshot = order(backendOrder.id)
            coEvery { ordersStore.getAll(USER_WALLET_ID) } returns listOf(STORED_ORDER)
            coEvery { orderRepository.findOrders(any(), any(), any()) } returnsMany listOf(
                TangemPayApiError.ServerUnavailable.left(),
                TangemPayApiError.UnknownWithoutCode.left(),
                listOf(backendSnapshot).right(),
            )

            // Act
            useCase(USER_WALLET_ID)

            // Assert
            coVerifyOrder {
                orderPoller.launchPolling(STORED_ORDER, null)
                orderRepository.findOrders(any(), any(), any())
                orderRepository.findOrders(any(), any(), any())
                orderRepository.findOrders(any(), any(), any())
                ordersStore.save(backendOrder)
                orderPoller.launchPolling(backendOrder, backendSnapshot)
            }
            assertThat(currentTime).isEqualTo(RETRY_DELAY_MILLIS * 2)
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN non retryable error WHEN invoke THEN backend is requested once and nothing is saved`(
        error: TangemPayApiError,
    ) = runTest {
        // Arrange
        coEvery { ordersStore.getAll(USER_WALLET_ID) } returns listOf(STORED_ORDER)
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns error.left()

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 1) { orderRepository.findOrders(any(), any(), any()) }
        coVerify(exactly = 0) { ordersStore.save(any()) }
        verify(exactly = 1) { orderPoller.launchPolling(STORED_ORDER, null) }
        assertThat(currentTime).isEqualTo(0)
    }

    private fun provideTestModels() = listOf(
        TangemPayApiError.RefreshTokenExpired,
        TangemPayApiError.NotFound,
        TangemPayApiError.Unspecified,
        TangemPayApiError.CustomerIsBlocked,
    )

    private fun order(id: String) = TangemPayOrder(
        id = id,
        status = TangemPayOrder.Status.PROCESSING,
        step = OrderStep.UNKNOWN,
        details = OrderDetails.CardFreeze(productInstanceId = "pi-1"),
    )

    private fun provideRequestedTypesModels() = listOf(
        RequestedTypesModel(
            isCardCloseReissueEnabled = false,
            isPlasticEnabled = false,
            expectedTypes = setOf(TangemPayOrder.Type.CARD_FREEZE, TangemPayOrder.Type.CARD_UNFREEZE),
        ),
        RequestedTypesModel(
            isCardCloseReissueEnabled = true,
            isPlasticEnabled = false,
            expectedTypes = setOf(
                TangemPayOrder.Type.CARD_FREEZE,
                TangemPayOrder.Type.CARD_UNFREEZE,
                TangemPayOrder.Type.CARD_CLOSE,
                TangemPayOrder.Type.CARD_REISSUE_VIRTUAL,
            ),
        ),
        RequestedTypesModel(
            isCardCloseReissueEnabled = false,
            isPlasticEnabled = true,
            expectedTypes = setOf(
                TangemPayOrder.Type.CARD_FREEZE,
                TangemPayOrder.Type.CARD_UNFREEZE,
                TangemPayOrder.Type.CARD_ACTIVATION_PLASTIC,
                TangemPayOrder.Type.CARD_REISSUE_PLASTIC,
            ),
        ),
        RequestedTypesModel(
            isCardCloseReissueEnabled = true,
            isPlasticEnabled = true,
            expectedTypes = setOf(
                TangemPayOrder.Type.CARD_FREEZE,
                TangemPayOrder.Type.CARD_UNFREEZE,
                TangemPayOrder.Type.CARD_CLOSE,
                TangemPayOrder.Type.CARD_REISSUE_VIRTUAL,
                TangemPayOrder.Type.CARD_ACTIVATION_PLASTIC,
                TangemPayOrder.Type.CARD_REISSUE_PLASTIC,
            ),
        ),
    )

    internal data class RequestedTypesModel(
        val isCardCloseReissueEnabled: Boolean,
        val isPlasticEnabled: Boolean,
        val expectedTypes: Set<TangemPayOrder.Type>,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("aabbcc")
        val STORED_ORDER = OrderRef(userWalletId = USER_WALLET_ID, id = "stored-order")
        const val RETRY_DELAY_MILLIS = 5_000L
    }
}