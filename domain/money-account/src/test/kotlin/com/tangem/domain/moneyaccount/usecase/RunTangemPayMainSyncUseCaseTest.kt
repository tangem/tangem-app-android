package com.tangem.domain.moneyaccount.usecase

import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.domain.tangempay.usecase.RestoreActiveCardOrdersUseCase
import com.tangem.domain.tangempay.usecase.bankofframp.ReportMoonpayTransferSentUseCase
import com.tangem.domain.tangempay.usecase.order.RestoreOrdersUseCase
import io.mockk.clearMocks
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class RunTangemPayMainSyncUseCaseTest {

    private val userWallet: UserWallet = mockk { every { walletId } returns USER_WALLET_ID }
    private val restoreOrdersUseCase: RestoreOrdersUseCase = mockk(relaxed = true)
    private val restoreActiveCardOrdersUseCase: RestoreActiveCardOrdersUseCase = mockk(relaxed = true)
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val reportMoonpayTransferSentUseCase: ReportMoonpayTransferSentUseCase = mockk(relaxed = true)
    private val statuses = MutableSharedFlow<AccountStatus.Payment>(replay = 1)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            restoreOrdersUseCase,
            restoreActiveCardOrdersUseCase,
            paymentAccountStatusSupplier,
            reportMoonpayTransferSentUseCase,
        )
        statuses.resetReplayCache()
        every { paymentAccountStatusSupplier(userWalletId = USER_WALLET_ID) } returns statuses
    }

    @Test
    fun `GIVEN synced status WHEN status emitted THEN orders are restored`() = runTest {
        // Arrange
        collectSyncFlow()

        // Act
        statuses.emit(status(VERIFIED))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { restoreOrdersUseCase(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN synced status WHEN another synced status emitted THEN orders are not restored again`() = runTest {
        // Arrange
        collectSyncFlow()
        statuses.emit(status(VERIFIED))
        advanceUntilIdle()

        // Act
        statuses.emit(status(PaymentAccountStatusValue.Empty))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { restoreOrdersUseCase(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN not synced status WHEN session becomes synced THEN orders are restored again`() = runTest {
        // Arrange
        collectSyncFlow()
        statuses.emit(status(VERIFIED))
        advanceUntilIdle()
        statuses.emit(status(PaymentAccountStatusValue.Error.NotSynced))
        advanceUntilIdle()

        // Act
        statuses.emit(status(VERIFIED))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 2) { restoreOrdersUseCase(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN not synced status WHEN sync started THEN orders are not restored`() = runTest {
        // Arrange
        collectSyncFlow()

        // Act
        statuses.emit(status(PaymentAccountStatusValue.Error.NotSynced))
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { restoreOrdersUseCase(any()) }
    }

    @Test
    fun `GIVEN wallet WHEN sync started THEN active card orders are restored`() = runTest {
        // Act
        collectSyncFlow()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { restoreActiveCardOrdersUseCase(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN wallet WHEN sync started THEN its signed MoonPay transfers are reported again`() = runTest {
        // Act
        collectSyncFlow()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { reportMoonpayTransferSentUseCase.reportSigned(USER_WALLET_ID) }
    }

    private fun status(value: PaymentAccountStatusValue): AccountStatus.Payment =
        AccountStatus.Payment(account = mockk(), value = value)

    private fun TestScope.collectSyncFlow() {
        RunTangemPayMainSyncUseCase(
            tangemPayWithdrawRepository = mockk(relaxed = true),
            restoreActiveCardOrdersUseCase = restoreActiveCardOrdersUseCase,
            restoreOrdersUseCase = restoreOrdersUseCase,
            pollTangemPayAccountStatusesUseCase = mockk(relaxed = true),
            paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            reportMoonpayTransferSentUseCase = reportMoonpayTransferSentUseCase,
        ).invoke(userWallet).launchIn(backgroundScope + UnconfinedTestDispatcher(testScheduler))
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("01")
        val VERIFIED = PaymentAccountStatusValue.Verified(StatusSource.ACTUAL)
    }
}