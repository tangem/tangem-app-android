package com.tangem.features.tangempay.addfunds

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.VirtualAccountOnramp
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.usecase.GetBankCredentialsUseCase
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.features.tangempay.TangemPayFeatureToggles
import com.tangem.features.tangempay.TangemPayModelTestBase
import com.tangem.features.tangempay.account.TangemPayAccountDetailsInnerRoute
import com.tangem.features.tangempay.bankCredentials
import com.tangem.features.tangempay.details.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.MockAccounts
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TangemPayAddFundsModelTest : TangemPayModelTestBase() {

    private val userWalletId = UserWalletId("1234567890ABCDEF")

    private val listener: AddFundsListener = mockk(relaxed = true)
    private val getBankCredentialsUseCase: GetBankCredentialsUseCase = mockk()
    private val tangemPayFeatureToggles: TangemPayFeatureToggles = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(listener, router, analytics, getBankCredentialsUseCase, tangemPayFeatureToggles)
        every { tangemPayFeatureToggles.isBankDetailsScreenLoadingEnabled } returns false
    }

    @Test
    fun `GIVEN banking details load WHEN bank transfer clicked THEN account details screen opens`() =
        runTest {
            // Arrange
            coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } returns bankCredentials().right()
            val model = createModel(VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID))

            // Act
            model.clickBankTransfer()
            advanceUntilIdle()

            // Assert
            verifyOrder {
                listener.onDismissAddFunds()
                router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(bankCredentials()), any())
            }
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.VaTopupButtonClicked>()) }
        }

    @Test
    fun `GIVEN screen loading toggle WHEN bank transfer clicked THEN details screen opens without loading them`() =
        runTest {
            // Arrange
            every { tangemPayFeatureToggles.isBankDetailsScreenLoadingEnabled } returns true
            val model = createModel(VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID))

            // Act
            model.clickBankTransfer()
            advanceUntilIdle()

            // Assert
            verifyOrder {
                listener.onDismissAddFunds()
                router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampDetails(), any())
            }
            verify(exactly = 1) { analytics.send(TangemPayAnalyticsEvents.VaTopupButtonClicked()) }
            coVerify(exactly = 0) { getBankCredentialsUseCase(any(), any()) }
            assertThat(model.bankTransferRow().isLoading).isFalse()
        }

    @Test
    fun `GIVEN banking details pending WHEN bank transfer clicked THEN the row loads until they arrive`() = runTest {
        // Arrange
        val pending = CompletableDeferred<BankCredentials>()
        coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } coAnswers { pending.await().right() }
        val model = createModel(VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID))

        // Act
        model.clickBankTransfer()
        advanceUntilIdle()

        // Assert
        assertThat(model.bankTransferRow().isLoading).isTrue()
        assertThat(model.bankTransferRow().accent).isEqualTo(TangemPayAddFundsItemUM.Accent.Info)
        assertThat(model.bankTransferRow().onClick).isNull()
        pending.complete(bankCredentials())
        advanceUntilIdle()
        verify(exactly = 1) { router.push(any(), any()) }
    }

    @Test
    fun `GIVEN banking details fail WHEN bank transfer clicked THEN host shows the error`() = runTest {
        // Arrange
        coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } returns TangemPayApiError.Unspecified.left()
        val model = createModel(VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID))

        // Act
        model.clickBankTransfer()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankingDetailsLoadFailed(PRODUCT_INSTANCE_ID) }
        verify(exactly = 0) { router.push(any(), any()) }
        assertThat(model.bankTransferRow().isLoading).isFalse()
        assertThat(model.bankTransferRow().onClick).isNotNull()
    }

    @Test
    fun `GIVEN banking details pending WHEN model destroyed THEN nothing is routed`() = runTest {
        // Arrange
        val pending = CompletableDeferred<BankCredentials>()
        coEvery { getBankCredentialsUseCase(userWalletId, PRODUCT_INSTANCE_ID) } coAnswers { pending.await().right() }
        val model = createModel(VirtualAccountOnramp.Available(productInstanceId = PRODUCT_INSTANCE_ID))
        model.clickBankTransfer()
        advanceUntilIdle()

        // Act
        model.onDestroy()
        pending.complete(bankCredentials())
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(any(), any()) }
        verify(exactly = 0) { listener.onDismissAddFunds() }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnboardingStates {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no banking details WHEN bank transfer clicked THEN onboarding screen opens`(
            onramp: VirtualAccountOnramp,
        ) = runTest {
            // Arrange
            val model = createModel(onramp)

            // Act
            model.clickBankTransfer()
            advanceUntilIdle()

            // Assert
            verifyOrder {
                listener.onDismissAddFunds()
                router.push(TangemPayAccountDetailsInnerRoute.BankTransferOnrampOnboarding, any())
            }
            verify(exactly = 1) { analytics.send(ofType<TangemPayAnalyticsEvents.VaTopupButtonClicked>()) }
            coVerify(exactly = 0) { getBankCredentialsUseCase(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            VirtualAccountOnramp.Eligible,
            VirtualAccountOnramp.Failed,
        )
    }

    @Test
    fun `GIVEN banking details being created WHEN add funds shown THEN bank transfer row inert`() =
        runTest {
            // Act
            val model = createModel(VirtualAccountOnramp.Processing)

            // Assert
            assertThat(model.bankTransferRow().onClick).isNull()
            assertThat(model.bankTransferRow().accent).isEqualTo(TangemPayAddFundsItemUM.Accent.Warning)
            verify(exactly = 0) { router.push(any(), any()) }
        }

    private fun TangemPayAddFundsModel.bankTransferRow(): TangemPayAddFundsItemUM = uiState.value.items.first {
        it.title == resourceReference(R.string.tangempay_topup_bank_transfer_title)
    }

    private fun TangemPayAddFundsModel.clickBankTransfer() {
        requireNotNull(bankTransferRow().onClick).invoke()
    }

    private fun TestScope.createModel(onramp: VirtualAccountOnramp) = TangemPayAddFundsModel(
        paramsContainer = MutableParamsContainer(
            TangemPayAddFundsComponent.Params(
                listener = listener,
                walletId = userWalletId,
                cryptoBalance = BigDecimal.ONE,
                fiatBalance = BigDecimal.ONE,
                depositAddress = "0xdeposit",
                cryptoCurrency = MockAccounts.createPaymentAccountToken(),
                virtualAccountOnramp = onramp,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        analytics = analytics,
        router = router,
        getBankCredentialsUseCase = getBankCredentialsUseCase,
        tangemPayFeatureToggles = tangemPayFeatureToggles,
    )

    private companion object {
        const val PRODUCT_INSTANCE_ID = "pi_account"
    }
}