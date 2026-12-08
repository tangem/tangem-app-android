package com.tangem.domain.tangempay.usecase.bankofframp

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.order.TangemPayOrderRepository
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.math.BigDecimal

internal class ReportMoonpayTransferSentUseCaseTest {

    private val orderRepository: TangemPayOrderRepository = mockk()
    private val draftStore = FakeDraftStore()
    private val useCase = ReportMoonpayTransferSentUseCase(orderRepository = orderRepository, draftStore = draftStore)

    @BeforeEach
    fun resetMocks() {
        clearMocks(orderRepository)
        draftStore.drafts.clear()
        draftStore.readFailure = null
        coEvery { orderRepository.reportBankOfframpTransferSent(WALLET, any(), any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN report accepted WHEN invoke THEN reported once with the draft key and the draft dropped`() = runTest {
        // Arrange
        draftStore.drafts += draft()

        // Act
        useCase(WALLET, draft())

        // Assert
        coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) }
        assertThat(draftStore.drafts).isEmpty()
    }

    @Test
    fun `GIVEN report fails twice WHEN invoke THEN retried with the same key until accepted`() = runTest {
        // Arrange
        draftStore.drafts += draft()
        coEvery { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) } returnsMany listOf(
            TangemPayApiError.UnknownWithoutCode.left(),
            TangemPayApiError.ServerUnavailable.left(),
            Unit.right(),
        )

        // Act
        useCase(WALLET, draft())

        // Assert
        coVerify(exactly = 3) { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) }
        assertThat(currentTime).isEqualTo(6_000L)
        assertThat(draftStore.drafts).isEmpty()
    }

    @Test
    fun `GIVEN report keeps failing WHEN invoke THEN six attempts and the signed draft kept`() = runTest {
        // Arrange
        draftStore.drafts += draft()
        coEvery { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) } returns
            TangemPayApiError.ServerUnavailable.left()

        // Act
        useCase(WALLET, draft())

        // Assert
        coVerify(exactly = 6) { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) }
        assertThat(draftStore.drafts).containsExactly(draft())
    }

    @Test
    fun `GIVEN order no longer awaits a report WHEN invoke THEN no retry and the draft dropped`() = runTest {
        // Arrange
        draftStore.drafts += draft()
        coEvery { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) } returns
            TangemPayApiError.OrderNotFound.left()

        // Act
        useCase(WALLET, draft())

        // Assert
        coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(any(), any(), any()) }
        assertThat(draftStore.drafts).isEmpty()
    }

    @Test
    fun `GIVEN signed and unsigned drafts WHEN reportSigned THEN only the signed one is reported`() = runTest {
        // Arrange
        val unsigned = draft(orderId = "order-2", isTransferSigned = false)
        draftStore.drafts += listOf(draft(), unsigned)

        // Act
        useCase.reportSigned(WALLET)

        // Assert
        coVerify(exactly = 1) { orderRepository.reportBankOfframpTransferSent(WALLET, ORDER_ID, REPORT_KEY) }
        coVerify(exactly = 0) { orderRepository.reportBankOfframpTransferSent(WALLET, "order-2", any()) }
        assertThat(draftStore.drafts).containsExactly(unsigned)
    }

    @Test
    fun `GIVEN drafts cannot be read WHEN reportSigned THEN nothing reported`() = runTest {
        // Arrange
        draftStore.readFailure = IOException("disk")

        // Act
        useCase.reportSigned(WALLET)

        // Assert
        coVerify(exactly = 0) { orderRepository.reportBankOfframpTransferSent(any(), any(), any()) }
    }

    private fun draft(orderId: String = ORDER_ID, isTransferSigned: Boolean = true) = MoonpayWithdrawDraft(
        orderId = orderId,
        productInstanceId = "pi-eur",
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.03"),
        currency = "EUR",
        recipientName = "Jane Doe",
        accountNumberTail = "3000",
        createdAtMillis = 1_000L,
        transferReportKey = REPORT_KEY,
        isTransferSigned = isTransferSigned,
    )

    private class FakeDraftStore : MoonpayWithdrawDraftStore {

        val drafts = mutableListOf<MoonpayWithdrawDraft>()

        var readFailure: Throwable? = null

        override suspend fun getAll(userWalletId: UserWalletId): List<MoonpayWithdrawDraft> {
            readFailure?.let { throw it }
            return drafts.toList()
        }

        override suspend fun save(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
            drafts.removeAll { it.orderId == draft.orderId }
            drafts += draft
        }

        override suspend fun remove(userWalletId: UserWalletId, orderId: String) {
            drafts.removeAll { it.orderId == orderId }
        }

        override suspend fun clear(userWalletId: UserWalletId) {
            drafts.clear()
        }
    }

    private companion object {
        val WALLET = UserWalletId("011")
        const val ORDER_ID = "order-1"
        const val REPORT_KEY = "report-1"
    }
}