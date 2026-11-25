package com.tangem.domain.moneyaccount.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class FetchTangemPayAccountStatusesUseCaseTest {

    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher = mockk()

    private val useCase = FetchTangemPayAccountStatusesUseCase(
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        moneyAccountStatusFetcher = moneyAccountStatusFetcher,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(paymentAccountStatusFetcher, moneyAccountStatusFetcher)
    }

    @Test
    fun `GIVEN both fetchers succeed WHEN invoke THEN both statuses fetched`() = runTest {
        // Arrange
        coEvery { paymentAccountStatusFetcher.invoke(PAYMENT_PARAMS) } returns Unit.right()
        coEvery { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 1) {
            paymentAccountStatusFetcher.invoke(PAYMENT_PARAMS)
            moneyAccountStatusFetcher.invoke(USER_WALLET_ID)
        }
    }

    @Test
    fun `GIVEN Payment fetch fails WHEN invoke THEN Money status still fetched`() = runTest {
        // Arrange
        coEvery { paymentAccountStatusFetcher.invoke(PAYMENT_PARAMS) } returns IllegalStateException("Error").left()
        coEvery { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()

        // Act
        useCase(USER_WALLET_ID)

        // Assert
        coVerify(exactly = 1) { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) }
    }

    @Test
    fun `GIVEN Payment fetch in progress WHEN invoke THEN Money status fetched concurrently`() = runTest {
        // Arrange
        coEvery { paymentAccountStatusFetcher.invoke(PAYMENT_PARAMS) } coAnswers { awaitCancellation() }
        coEvery { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) } returns Unit.right()

        // Act
        val job = launch { useCase(USER_WALLET_ID) }
        runCurrent()

        // Assert
        coVerify(exactly = 1) { moneyAccountStatusFetcher.invoke(USER_WALLET_ID) }
        assertThat(job.isCompleted).isFalse()

        job.cancel()
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val PAYMENT_PARAMS = PaymentAccountStatusFetcher.Params(USER_WALLET_ID)
    }
}