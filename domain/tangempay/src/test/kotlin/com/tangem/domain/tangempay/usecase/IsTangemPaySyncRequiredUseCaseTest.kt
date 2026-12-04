package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class IsTangemPaySyncRequiredUseCaseTest {

    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher = mockk()
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()

    private val useCase = IsTangemPaySyncRequiredUseCase(
        paymentAccountStatusFetcher = paymentAccountStatusFetcher,
        paymentAccountStatusSupplier = paymentAccountStatusSupplier,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(paymentAccountStatusFetcher, paymentAccountStatusSupplier)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fetched Tangem Pay status WHEN invoke THEN sync required only when not synced`(
        model: SyncRequiredModel,
    ) = runTest {
        // Arrange
        coEvery { paymentAccountStatusFetcher(USER_WALLET_ID) } returns Either.Right(Unit)
        coEvery { paymentAccountStatusSupplier.getSyncOrNull(USER_WALLET_ID) } returns model.status?.let(::paymentStatus)

        // Act
        val actual = useCase(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(Either.Right(model.expected))
        coVerifyOrder {
            paymentAccountStatusFetcher(USER_WALLET_ID)
            paymentAccountStatusSupplier.getSyncOrNull(USER_WALLET_ID)
        }
    }

    @Test
    fun `GIVEN status fetch failed WHEN invoke THEN returns error AND status not read`() = runTest {
        // Arrange
        coEvery { paymentAccountStatusFetcher(USER_WALLET_ID) } returns Either.Left(IllegalStateException("fetch"))

        // Act
        val actual = useCase(USER_WALLET_ID)

        // Assert
        assertThat(actual).isEqualTo(Either.Left(TangemPayApiError.Unspecified))
        coVerify(exactly = 0) { paymentAccountStatusSupplier.getSyncOrNull(any<UserWalletId>()) }
    }

    private fun provideTestModels() = listOf(
        SyncRequiredModel(status = PaymentAccountStatusValue.Error.NotSynced, expected = true),
        SyncRequiredModel(status = PaymentAccountStatusValue.Error.ExposedDevice, expected = false),
        SyncRequiredModel(status = PaymentAccountStatusValue.Error.Unavailable, expected = false),
        SyncRequiredModel(status = PaymentAccountStatusValue.Empty, expected = false),
        SyncRequiredModel(status = null, expected = false),
    )

    private fun paymentStatus(value: PaymentAccountStatusValue): AccountStatus.Payment {
        return AccountStatus.Payment(account = Account.Payment(userWalletId = USER_WALLET_ID), value = value)
    }

    internal data class SyncRequiredModel(
        val status: PaymentAccountStatusValue?,
        val expected: Boolean,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
    }
}