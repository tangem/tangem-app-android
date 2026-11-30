package com.tangem.domain.tangempay.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.model.Order
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStatus
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.OrderType
import com.tangem.domain.tangempay.model.PlasticCardOrder
import com.tangem.domain.tangempay.model.ShippingAddress
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.TangemPayOrderInfo
import com.tangem.domain.tangempay.order.OrderLaunch
import com.tangem.domain.tangempay.order.OrderPollingState
import com.tangem.domain.tangempay.order.OrderRef
import com.tangem.domain.tangempay.order.RunningOrder
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.CustomerOrderRepository
import com.tangem.domain.tangempay.repository.TangemPayReissueCardRepository
import com.tangem.domain.tangempay.usecase.order.StartOrderUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class ReissuePlasticCardUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val startOrderUseCase: StartOrderUseCase = mockk()
    private val customerOrderRepository: CustomerOrderRepository = mockk()
    private val reissueCardRepository: TangemPayReissueCardRepository = mockk(relaxed = true)
    private val startTangemPayOrderPollingUseCase: StartTangemPayOrderPollingUseCase = mockk(relaxed = true)
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()
    private val useCase = ReissuePlasticCardUseCase(
        orderRepository = orderRepository,
        startOrderUseCase = startOrderUseCase,
        customerOrderRepository = customerOrderRepository,
        reissueCardRepository = reissueCardRepository,
        startTangemPayOrderPollingUseCase = startTangemPayOrderPollingUseCase,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            orderRepository,
            startOrderUseCase,
            customerOrderRepository,
            reissueCardRepository,
            startTangemPayOrderPollingUseCase,
            tangemPayFeatureToggles,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class LegacyPolling {

        @BeforeEach
        fun setUp() {
            every { tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled } returns false
        }

        @Test
        fun `GIVEN a created reissue order WHEN invoked THEN the source card is marked as reissuing`() = runTest {
            // Arrange
            givenNoActiveOrders()
            val created = order(id = "created", status = OrderStatus.PROCESSING)
            coEvery { customerOrderRepository.createOrder(any(), any(), any()) } returns created.right()

            // Act
            invokeUseCase()

            // Assert
            coVerify(exactly = 1) { reissueCardRepository.storeReissueOrderId(SOURCE_CARD_ID, created.id) }
        }

        @Test
        fun `GIVEN the order is not created WHEN invoked THEN the source card is not marked as reissuing`() = runTest {
            // Arrange
            givenNoActiveOrders()
            coEvery {
                customerOrderRepository.createOrder(any(), any(), any())
            } returns TangemPayApiError.CardReissuePlasticInvalidSourceCard.left()

            // Act
            invokeUseCase()

            // Assert
            coVerify(exactly = 0) { reissueCardRepository.storeReissueOrderId(any(), any()) }
        }

        @Test
        fun `GIVEN no active reissue order WHEN invoked THEN creates the order with the source card and spec`() = runTest {
            // Arrange
            givenNoActiveOrders()
            val created = order(id = "created", status = OrderStatus.PROCESSING)
            coEvery {
                customerOrderRepository.createOrder(
                    userWalletId = USER_WALLET_ID,
                    request = CustomerOrderRequest.PlasticCardReissue(
                        sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                        order = plasticCardOrder(),
                    ),
                    idempotencyKey = IDEMPOTENCY_KEY,
                )
            } returns created.right()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) {
                startTangemPayOrderPollingUseCase(
                    order = TangemPayOrderInfo.fromOrder(created),
                    userWalletId = USER_WALLET_ID,
                    onOrderStateChange = any(),
                )
            }
        }

        @Test
        fun `GIVEN a reissue order is created WHEN invoked THEN it is filtered by the plastic reissue type`() = runTest {
            // Arrange
            givenNoActiveOrders()
            coEvery {
                customerOrderRepository.createOrder(any(), any(), any())
            } returns order(id = "created", status = OrderStatus.NEW).right()

            // Act
            invokeUseCase()

            // Assert
            coVerify(exactly = 1) {
                customerOrderRepository.findOrders(
                    userWalletId = USER_WALLET_ID,
                    types = setOf(OrderType.CARD_REISSUE_PLASTIC_RAIN),
                    statuses = setOf(OrderStatus.NEW, OrderStatus.PROCESSING),
                )
            }
        }

        @Test
        fun `GIVEN an active reissue order for the same card WHEN invoked THEN raises CardReissuePlasticActiveOrderExists`() =
            runTest {
                // Arrange
                coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                    listOf(
                        order(
                            id = "existing",
                            status = OrderStatus.PROCESSING,
                            sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                        ),
                    ).right()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.CardReissuePlasticActiveOrderExists)
                coVerify(exactly = 0) { customerOrderRepository.createOrder(any(), any(), any()) }
                coVerify(exactly = 0) { startTangemPayOrderPollingUseCase(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN an active reissue order for another card WHEN invoked THEN the order is still created`() = runTest {
            // Arrange
            coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                listOf(
                    order(id = "other", status = OrderStatus.PROCESSING, sourceProductInstanceId = "pi_other_0002"),
                ).right()
            val created = order(id = "created", status = OrderStatus.NEW)
            coEvery {
                customerOrderRepository.createOrder(any(), any(), any())
            } returns created.right()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) { customerOrderRepository.createOrder(any(), any(), any()) }
        }

        @Test
        fun `GIVEN an active order whose new instance id equals the source card WHEN invoked THEN order is created`() =
            runTest {
                // Arrange
                coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                    listOf(
                        order(
                            id = "other",
                            status = OrderStatus.PROCESSING,
                            sourceProductInstanceId = "pi_other_0002",
                            productInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                        ),
                    ).right()
                val created = order(id = "created", status = OrderStatus.NEW)
                coEvery {
                    customerOrderRepository.createOrder(any(), any(), any())
                } returns created.right()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 1) { customerOrderRepository.createOrder(any(), any(), any()) }
            }

        @Test
        fun `GIVEN a terminal reissue order for the same card WHEN invoked THEN creates a new order`() = runTest {
            // Arrange
            coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                listOf(
                    order(
                        id = "done",
                        status = OrderStatus.COMPLETED,
                        sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                    ),
                ).right()
            val created = order(id = "created", status = OrderStatus.NEW)
            coEvery {
                customerOrderRepository.createOrder(any(), any(), any())
            } returns created.right()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) { customerOrderRepository.createOrder(any(), any(), any()) }
        }

        @Test
        fun `GIVEN findOrders fails WHEN invoked THEN the typed error is propagated`() = runTest {
            // Arrange
            coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                TangemPayApiError.ServerUnavailable.left()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.ServerUnavailable)
            coVerify(exactly = 0) { customerOrderRepository.createOrder(any(), any(), any()) }
        }

        @Test
        fun `GIVEN the backend rejects the order WHEN invoked THEN no polling starts and the error is propagated`() =
            runTest {
                // Arrange
                givenNoActiveOrders()
                coEvery {
                    customerOrderRepository.createOrder(any(), any(), any())
                } returns TangemPayApiError.CardReissuePlasticInsufficientBalance.left()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.CardReissuePlasticInsufficientBalance)
                coVerify(exactly = 0) { startTangemPayOrderPollingUseCase(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN order creation throws WHEN invoked THEN collapses to Unspecified`() = runTest {
            // Arrange
            givenNoActiveOrders()
            coEvery {
                customerOrderRepository.createOrder(any(), any(), any())
            } throws IllegalStateException("Can not find customer address")

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result.leftOrNull()).isEqualTo(TangemPayApiError.Unspecified)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OrderFramework {

        @BeforeEach
        fun setUp() {
            every { tangemPayFeatureToggles.isPlasticOrderFrameworkEnabled } returns true
        }

        @Test
        fun `GIVEN no active reissue order WHEN invoked THEN starts a reissue order instead of legacy polling`() =
            runTest {
                // Arrange
                givenNoActiveFrameworkOrders()
                coEvery { startOrderUseCase(USER_WALLET_ID, reissueLaunch) } returns RUNNING_ORDER.right()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result).isEqualTo(Unit.right())
                coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, reissueLaunch) }
                coVerify(exactly = 0) { customerOrderRepository.createOrder(any(), any(), any()) }
                coVerify(exactly = 0) { reissueCardRepository.storeReissueOrderId(any(), any()) }
                coVerify(exactly = 0) { startTangemPayOrderPollingUseCase(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN a reissue order is started WHEN invoked THEN active orders are looked up by the plastic reissue type`() =
            runTest {
                // Arrange
                givenNoActiveFrameworkOrders()
                coEvery { startOrderUseCase(any(), any()) } returns RUNNING_ORDER.right()

                // Act
                invokeUseCase()

                // Assert
                coVerify(exactly = 1) {
                    orderRepository.findOrders(
                        userWalletId = USER_WALLET_ID,
                        types = setOf(TangemPayOrder.Type.CARD_REISSUE_PLASTIC),
                        statuses = setOf(TangemPayOrder.Status.NEW, TangemPayOrder.Status.PROCESSING),
                    )
                }
            }

        @Test
        fun `GIVEN an active reissue order for the same card WHEN invoked THEN raises CardReissuePlasticActiveOrderExists`() =
            runTest {
                // Arrange
                coEvery { orderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                    listOf(
                        frameworkOrder(
                            status = TangemPayOrder.Status.PROCESSING,
                            sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                        ),
                    ).right()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result).isEqualTo(TangemPayApiError.CardReissuePlasticActiveOrderExists.left())
                coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
            }

        @Test
        fun `GIVEN an active reissue order for another card WHEN invoked THEN the order is still started`() = runTest {
            // Arrange
            coEvery { orderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                listOf(
                    frameworkOrder(
                        status = TangemPayOrder.Status.PROCESSING,
                        sourceProductInstanceId = "pi_other_0002",
                        productInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                    ),
                ).right()
            coEvery { startOrderUseCase(USER_WALLET_ID, reissueLaunch) } returns RUNNING_ORDER.right()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(Unit.right())
            coVerify(exactly = 1) { startOrderUseCase(USER_WALLET_ID, reissueLaunch) }
        }

        @Test
        fun `GIVEN a terminal reissue order for the same card WHEN invoked THEN the order is still started`() =
            runTest {
                // Arrange
                coEvery { orderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                    listOf(
                        frameworkOrder(
                            status = TangemPayOrder.Status.COMPLETED,
                            sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
                        ),
                    ).right()
                coEvery { startOrderUseCase(USER_WALLET_ID, reissueLaunch) } returns RUNNING_ORDER.right()

                // Act
                val result = invokeUseCase()

                // Assert
                assertThat(result).isEqualTo(Unit.right())
            }

        @Test
        fun `GIVEN findOrders fails WHEN invoked THEN the typed error is propagated`() = runTest {
            // Arrange
            coEvery { orderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns
                TangemPayApiError.ServerUnavailable.left()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.ServerUnavailable.left())
            coVerify(exactly = 0) { startOrderUseCase(any(), any()) }
        }

        @Test
        fun `GIVEN the backend rejects the order WHEN invoked THEN the error is propagated`() = runTest {
            // Arrange
            givenNoActiveFrameworkOrders()
            coEvery {
                startOrderUseCase(USER_WALLET_ID, reissueLaunch)
            } returns TangemPayApiError.CardReissuePlasticInsufficientBalance.left()

            // Act
            val result = invokeUseCase()

            // Assert
            assertThat(result).isEqualTo(TangemPayApiError.CardReissuePlasticInsufficientBalance.left())
        }
    }

    private suspend fun invokeUseCase() = useCase(
        userWalletId = USER_WALLET_ID,
        sourceProductInstanceId = SOURCE_PRODUCT_INSTANCE_ID,
        sourceCardId = SOURCE_CARD_ID,
        plasticCardOrder = plasticCardOrder(),
        idempotencyKey = IDEMPOTENCY_KEY,
    )

    private fun givenNoActiveOrders() {
        coEvery { customerOrderRepository.findOrders(USER_WALLET_ID, any(), any()) } returns emptyList<Order>().right()
    }

    private fun givenNoActiveFrameworkOrders() {
        coEvery {
            orderRepository.findOrders(USER_WALLET_ID, any(), any())
        } returns emptyList<TangemPayOrder>().right()
    }

    private fun frameworkOrder(
        status: TangemPayOrder.Status,
        sourceProductInstanceId: String,
        productInstanceId: String? = null,
    ) = TangemPayOrder(
        id = "existing",
        status = status,
        step = OrderStep.UNKNOWN,
        details = OrderDetails.CardReissuePlastic(
            sourceProductInstanceId = sourceProductInstanceId,
            productInstanceId = productInstanceId,
            embossName = null,
        ),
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

    private fun order(
        id: String,
        status: OrderStatus,
        sourceProductInstanceId: String? = null,
        productInstanceId: String? = null,
    ) = Order(
        id = id,
        customerId = "customer",
        type = OrderType.CARD_REISSUE_PLASTIC_RAIN,
        status = status,
        step = OrderStep.UNKNOWN,
        stepChangeCode = null,
        productInstanceId = productInstanceId,
        paymentAccountId = null,
        cardId = null,
        toTariffPlanId = null,
        withdrawTxHash = null,
        createdAt = null,
        updatedAt = null,
        sourceProductInstanceId = sourceProductInstanceId,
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