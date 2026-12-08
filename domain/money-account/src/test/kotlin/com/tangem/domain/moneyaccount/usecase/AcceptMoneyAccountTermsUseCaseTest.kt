package com.tangem.domain.moneyaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class AcceptMoneyAccountTermsUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val pollTangemPayAccountStatusesUseCase: PollTangemPayAccountStatusesUseCase = mockk()

    private val useCase = AcceptMoneyAccountTermsUseCase(
        orderRepository = orderRepository,
        pollTangemPayAccountStatusesUseCase = pollTangemPayAccountStatusesUseCase,
        appCoroutineScope = TestAppCoroutineScope(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository, pollTangemPayAccountStatusesUseCase)
        every { pollTangemPayAccountStatusesUseCase(any()) } returns emptyFlow()
    }

    @Test
    fun `GIVEN terms accepted WHEN invoke THEN document ids sent and status polling started`() = runTest {
        // Arrange
        coEvery {
            orderRepository.acceptAccountIssueTerms(USER_WALLET_ID, ORDER_ID, DOCUMENT_IDS, any())
        } returns Unit.right()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, orderId = ORDER_ID, documentIds = DOCUMENT_IDS)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
        coVerify(exactly = 1) {
            orderRepository.acceptAccountIssueTerms(
                userWalletId = USER_WALLET_ID,
                orderId = ORDER_ID,
                documentIds = DOCUMENT_IDS,
                idempotencyKey = any(),
            )
        }
        verify(exactly = 1) { pollTangemPayAccountStatusesUseCase(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN terms acceptance fails WHEN invoke THEN error returned and no polling`() = runTest {
        // Arrange
        coEvery {
            orderRepository.acceptAccountIssueTerms(USER_WALLET_ID, ORDER_ID, DOCUMENT_IDS, any())
        } returns TangemPayApiError.OrderNotFound.left()

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, orderId = ORDER_ID, documentIds = DOCUMENT_IDS)

        // Assert
        assertThat(actual).isEqualTo(TangemPayApiError.OrderNotFound.left())
        verify(exactly = 0) { pollTangemPayAccountStatusesUseCase(any()) }
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "0123456789ABCDEF")
        const val ORDER_ID = "order-1"
        val DOCUMENT_IDS = listOf("doc-1", "doc-2")
    }
}