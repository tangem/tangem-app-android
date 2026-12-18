package com.tangem.features.moneyaccount.main.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.model.AccountIssueWalletSignResult
import com.tangem.domain.moneyaccount.usecase.SignAccountIssueWalletMessageUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.moneyaccount.main.component.MoneyAccountEurVerifiedFeatureEntry
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class MoneyAccountEurVerifiedModelTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val signAccountIssueWalletMessageUseCase: SignAccountIssueWalletMessageUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(getUserWalletUseCase, signAccountIssueWalletMessageUseCase, router, uiMessageSender)
        clearMocks(analyticsEventHandler)
        every { getUserWalletUseCase(USER_WALLET_ID) } returns mockk<UserWallet.Cold>().right()
    }

    @Test
    fun `GIVEN verified screen WHEN model created THEN eur verified screen opened sent`() = runTest {
        // Act
        val model = createModel()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(MoneyAccountAnalyticsEvents.AccountVerifiedScreenOpened(MoneyAccountCurrency.EUR))
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN cold wallet WHEN model created THEN activate button has Tangem icon`() = runTest {
        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.activateIconEnd).isInstanceOf(TangemIconUM.Icon::class.java)
        assertThat(model.uiState.value.isActivationInProgress).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN hot wallet WHEN model created THEN activate button has no icon`() = runTest {
        // Arrange
        every { getUserWalletUseCase(USER_WALLET_ID) } returns mockk<UserWallet.Hot>().right()

        // Act
        val model = createModel()

        // Assert
        assertThat(model.uiState.value.activateIconEnd).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN message signed WHEN activate clicked THEN onboarding success replaces the screen`() = runTest {
        // Arrange
        coEvery { signAccountIssueWalletMessageUseCase(USER_WALLET_ID, ORDER_ID, any()) } returns
            AccountIssueWalletSignResult.Signed.right()
        val model = createModel()

        // Act
        model.uiState.value.onActivateClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.replaceCurrent(
                TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(
                    product = TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_EUR,
                ),
                any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN user cancels signing WHEN activate clicked THEN progress reset without navigation or dialog`() =
        runTest {
            // Arrange
            coEvery { signAccountIssueWalletMessageUseCase(USER_WALLET_ID, ORDER_ID, any()) } returns
                AccountIssueWalletSignResult.Cancelled.right()
            val model = createModel()

            // Act
            model.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.isActivationInProgress).isFalse()
            verify(exactly = 0) { router.replaceCurrent(any(), any()) }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN signing fails WHEN activate clicked THEN progress reset and error dialog shown`() = runTest {
        // Arrange
        coEvery { signAccountIssueWalletMessageUseCase(USER_WALLET_ID, ORDER_ID, any()) } returns
            TangemPayApiError.SignWithdrawError.left()
        val model = createModel()

        // Act
        model.uiState.value.onActivateClick()
        advanceUntilIdle()

        // Assert
        assertThat(model.uiState.value.isActivationInProgress).isFalse()
        verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
        verify(exactly = 0) { router.replaceCurrent(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN two attempts WHEN activate clicked twice THEN the same idempotency key is reused`() = runTest {
        // Arrange
        val keys = mutableListOf<String>()
        coEvery { signAccountIssueWalletMessageUseCase(USER_WALLET_ID, ORDER_ID, capture(keys)) } returns
            AccountIssueWalletSignResult.Cancelled.right()
        val model = createModel()

        // Act
        model.uiState.value.onActivateClick()
        advanceUntilIdle()
        model.uiState.value.onActivateClick()
        advanceUntilIdle()

        // Assert
        assertThat(keys).hasSize(2)
        assertThat(keys.distinct()).hasSize(1)
        coVerify(exactly = 2) { signAccountIssueWalletMessageUseCase(USER_WALLET_ID, ORDER_ID, any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN screen shown WHEN close clicked THEN router pops`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        model.uiState.value.onCloseClick()

        // Assert
        verify(exactly = 1) { router.pop(any()) }
        model.onDestroy()
    }

    private fun TestScope.createModel() = MoneyAccountEurVerifiedModel(
        paramsContainer = MutableParamsContainer(
            MoneyAccountEurVerifiedFeatureEntry(userWalletId = USER_WALLET_ID, orderId = ORDER_ID),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getUserWalletUseCase = getUserWalletUseCase,
        signAccountIssueWalletMessageUseCase = signAccountIssueWalletMessageUseCase,
        router = router,
        uiMessageSender = uiMessageSender,
        analyticsEventHandler = analyticsEventHandler,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("0011")
        const val ORDER_ID = "order-1"
    }
}