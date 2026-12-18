package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.OrderDetails
import com.tangem.domain.tangempay.model.OrderStep
import com.tangem.domain.tangempay.model.TangemPayOrder
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import kotlin.time.Duration.Companion.seconds

internal class MoonpayWithdrawOrdersTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val draftStore: MoonpayWithdrawDraftStore = mockk()

    private val orders = MoonpayWithdrawOrders(
        orderRepository = orderRepository,
        bankOfframpOrderRepository = mockk(),
        draftStore = draftStore,
        reportMoonpayTransferSentUseCase = mockk(),
        appCoroutineScope = mockk(),
    )

    @Test
    fun `GIVEN payouts of several accounts WHEN payouts found THEN the account ones with their drafts`() = runTest {
        // Arrange
        val withDraft = order(id = "order-1")
        val withoutDraft = order(id = "order-2")
        val draft = draft(orderId = "order-1")
        coEvery {
            orderRepository.findOrders(
                userWalletId = USER_WALLET_ID,
                types = setOf(TangemPayOrder.Type.BANK_OFFRAMP_MOONPAY),
                statuses = setOf(
                    TangemPayOrder.Status.NEW,
                    TangemPayOrder.Status.PROCESSING,
                    TangemPayOrder.Status.CANCELED,
                ),
            )
        } returns listOf(withDraft, order(id = "order-3", productInstanceId = "instance-usd"), withoutDraft).right()
        coEvery { draftStore.getAll(USER_WALLET_ID) } returns listOf(draft, draft(orderId = "order-3"))

        // Act
        val actual = orders.findPayouts(userWalletId = USER_WALLET_ID, productInstanceId = PRODUCT_INSTANCE_ID)

        // Assert
        assertThat(actual).containsExactly(
            MoonpayPayout(order = withDraft, draft = draft),
            MoonpayPayout(order = withoutDraft, draft = null),
        ).inOrder()
    }

    @Test
    fun `GIVEN orders cannot be read WHEN payouts found THEN nothing is returned`() = runTest {
        // Arrange
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns TangemPayApiError.OrderNotFound.left()

        // Act
        val actual = orders.findPayouts(userWalletId = USER_WALLET_ID, productInstanceId = PRODUCT_INSTANCE_ID)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN drafts cannot be read WHEN payouts found THEN payouts come without drafts`() = runTest {
        // Arrange
        val order = order(id = "order-1")
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns listOf(order).right()
        coEvery { draftStore.getAll(USER_WALLET_ID) } throws IllegalStateException("corrupted")

        // Act
        val actual = orders.findPayouts(userWalletId = USER_WALLET_ID, productInstanceId = PRODUCT_INSTANCE_ID)

        // Assert
        assertThat(actual).containsExactly(MoonpayPayout(order = order, draft = null))
    }

    @Test
    fun `GIVEN orders cannot be read WHEN active order found THEN the error is returned`() = runTest {
        // Arrange
        coEvery { orderRepository.findOrders(any(), any(), any()) } returns TangemPayApiError.OrderNotFound.left()

        // Act
        val actual = orders.findActiveOrder(userWalletId = USER_WALLET_ID, productInstanceId = PRODUCT_INSTANCE_ID)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.OrderNotFound.left())
    }

    @Test
    fun `GIVEN only other accounts have active orders WHEN active order found THEN none is returned`() = runTest {
        // Arrange
        coEvery {
            orderRepository.findOrders(
                userWalletId = USER_WALLET_ID,
                types = setOf(TangemPayOrder.Type.BANK_OFFRAMP_MOONPAY),
                statuses = setOf(TangemPayOrder.Status.NEW, TangemPayOrder.Status.PROCESSING),
            )
        } returns listOf(order(id = "order-1", productInstanceId = "instance-usd")).right()

        // Act
        val actual = orders.findActiveOrder(userWalletId = USER_WALLET_ID, productInstanceId = PRODUCT_INSTANCE_ID)

        // Assert
        assertThat(actual).isEqualTo(null.right())
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class AwaitCancel {

        @BeforeEach
        fun resetMocks() {
            clearMocks(orderRepository)
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN order reads WHEN cancel awaited THEN the wait ends with the order or after the timeout`(
            model: AwaitCancelModel,
        ) = runTest {
            // Arrange
            coEvery { orderRepository.getOrder(USER_WALLET_ID, ORDER_ID) } returnsMany model.reads

            // Act
            orders.awaitCancel(userWalletId = USER_WALLET_ID, orderId = ORDER_ID, timeout = 5.seconds)

            // Assert
            assertThat(currentTime).isEqualTo(model.expectedWaitMillis)
        }

        private fun provideTestModels() = listOf(
            AwaitCancelModel(
                name = "canceled",
                reads = listOf(order(id = ORDER_ID, status = TangemPayOrder.Status.CANCELED).right()),
                expectedWaitMillis = 0L,
            ),
            AwaitCancelModel(
                name = "completed",
                reads = listOf(order(id = ORDER_ID, status = TangemPayOrder.Status.COMPLETED).right()),
                expectedWaitMillis = 0L,
            ),
            AwaitCancelModel(
                name = "not found",
                reads = listOf(TangemPayApiError.OrderNotFound.left()),
                expectedWaitMillis = 0L,
            ),
            AwaitCancelModel(
                name = "canceled after a failed read",
                reads = listOf(
                    order(id = ORDER_ID).right(),
                    TangemPayApiError.ServerUnavailable.left(),
                    order(id = ORDER_ID, status = TangemPayOrder.Status.CANCELED).right(),
                ),
                expectedWaitMillis = 2_000L,
            ),
            AwaitCancelModel(
                name = "never ends",
                reads = listOf(order(id = ORDER_ID).right()),
                expectedWaitMillis = 5_000L,
            ),
        )
    }

    internal data class AwaitCancelModel(
        val name: String,
        val reads: List<Either<TangemPayApiError, TangemPayOrder>>,
        val expectedWaitMillis: Long,
    ) {
        override fun toString(): String = name
    }

    private fun order(
        id: String,
        productInstanceId: String = PRODUCT_INSTANCE_ID,
        status: TangemPayOrder.Status = TangemPayOrder.Status.PROCESSING,
    ) = TangemPayOrder(
        id = id,
        status = status,
        step = OrderStep.AWAITING_TRANSFER,
        details = OrderDetails.BankOfframpMoonpay(
            productInstanceId = productInstanceId,
            bankAccountId = "bank-account-1",
            depositAddress = "0xdeposit",
        ),
    )

    private fun draft(orderId: String) = MoonpayWithdrawDraft(
        orderId = orderId,
        productInstanceId = PRODUCT_INSTANCE_ID,
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.01"),
        currency = "EUR",
        recipientName = "Anna Schmidt",
        accountNumberTail = "3000",
        createdAtMillis = 0L,
        transferReportKey = "report-key",
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val PRODUCT_INSTANCE_ID = "instance-eur"
        const val ORDER_ID = "order-1"
    }
}