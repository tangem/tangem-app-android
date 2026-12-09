package com.tangem.features.moneyaccount.main.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.analytics.MoneyAccountOfferAnalyticsSender
import com.tangem.domain.moneyaccount.model.IssueMoneyAccountError
import com.tangem.domain.moneyaccount.usecase.IssueMoneyAccountUseCase
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.moneyaccount.main.component.MoneyAccountActivationComponent
import com.tangem.features.moneyaccount.main.ui.state.MoneyAccountActivationUM
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource
import com.tangem.features.moneyaccount.main.impl.R as ImplR

internal class MoneyAccountActivationModelTest {

    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val issueMoneyAccountUseCase: IssueMoneyAccountUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val uiMessageSender: UiMessageSender = mockk(relaxed = true)
    private val urlOpener: UrlOpener = mockk(relaxed = true)
    private val callback: MoneyAccountActivationComponent.ModelCallback = mockk(relaxed = true)
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()
    private val offerAnalyticsSender: MoneyAccountOfferAnalyticsSender = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            getUserWalletUseCase,
            issueMoneyAccountUseCase,
            router,
            uiMessageSender,
            urlOpener,
            callback,
            moneyAccountFeatureToggles,
            offerAnalyticsSender,
        )
        every { getUserWalletUseCase(USER_WALLET_ID) } returns mockk<UserWallet.Cold>().right()
        every { moneyAccountFeatureToggles.isEurEnabled } returns true
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Init {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN user wallet WHEN model created THEN cold wallet flag resolved`(model: WalletModel) = runTest {
            // Arrange
            every { getUserWalletUseCase(USER_WALLET_ID) } returns model.userWallet

            // Act
            val activationModel = createModel()

            // Assert
            assertThat(activationModel.uiState.value.isColdWallet).isEqualTo(model.expectedIsColdWallet)
            assertThat(activationModel.uiState.value.isActivationInProgress).isFalse()
            activationModel.onDestroy()
        }

        @ParameterizedTest
        @MethodSource("provideCurrencyModels")
        fun `GIVEN currency WHEN model created THEN header and button text match currency`(
            model: CurrencyModel,
        ) = runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isEurEnabled } returns model.isEurEnabled

            // Act
            val activationModel = createModel(currency = model.currency)

            // Assert
            assertThat(activationModel.uiState.value.header).isEqualTo(model.expectedHeader)
            assertThat(activationModel.uiState.value.activateButtonText).isEqualTo(model.expectedButtonText)
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN eur offer WHEN model created THEN offer opened analytics sent`() = runTest {
            // Act
            val activationModel = createModel(currency = MoneyAccountCurrency.EUR)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                offerAnalyticsSender.onOfferOpened(userWalletId = USER_WALLET_ID, currency = MoneyAccountCurrency.EUR)
            }
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN usd offer WHEN model created THEN offer opened analytics not sent`() = runTest {
            // Act
            val activationModel = createModel(currency = MoneyAccountCurrency.USD)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) { offerAnalyticsSender.onOfferOpened(any(), any()) }
            activationModel.onDestroy()
        }

        private fun provideCurrencyModels() = listOf(
            CurrencyModel(
                name = "USD, EUR disabled",
                currency = MoneyAccountCurrency.USD,
                isEurEnabled = false,
                expectedHeader = MoneyAccountActivationUM.HeaderUM(
                    icon = MoneyAccountActivationUM.IconUM.MoneyAvatar,
                    title = resourceReference(R.string.money_account_main_name),
                    description = resourceReference(R.string.money_account_main_status_dialog_not_started_description),
                ),
                expectedButtonText = resourceReference(R.string.common_activate),
            ),
            CurrencyModel(
                name = "USD, EUR enabled",
                currency = MoneyAccountCurrency.USD,
                isEurEnabled = true,
                expectedHeader = MoneyAccountActivationUM.HeaderUM(
                    icon = MoneyAccountActivationUM.IconUM.Flag(res = ImplR.drawable.img_flag_usa_40),
                    title = resourceReference(R.string.money_account_main_name),
                    description = resourceReference(R.string.money_account_main_status_dialog_not_started_description),
                ),
                expectedButtonText = resourceReference(R.string.common_activate),
            ),
            CurrencyModel(
                name = "EUR",
                currency = MoneyAccountCurrency.EUR,
                isEurEnabled = true,
                expectedHeader = MoneyAccountActivationUM.HeaderUM(
                    icon = MoneyAccountActivationUM.IconUM.Flag(res = ImplR.drawable.img_flag_eu_40),
                    title = resourceReference(R.string.money_account_eur_main_name),
                    description = resourceReference(
                        R.string.money_account_eur_main_status_dialog_not_started_description,
                    ),
                ),
                expectedButtonText = resourceReference(R.string.common_get_started),
            ),
        )

        private fun provideTestModels() = listOf(
            WalletModel(name = "cold", userWallet = mockk<UserWallet.Cold>().right(), expectedIsColdWallet = true),
            WalletModel(name = "hot", userWallet = mockk<UserWallet.Hot>().right(), expectedIsColdWallet = false),
            WalletModel(
                name = "not found",
                userWallet = GetUserWalletError.UserWalletNotFound.left(),
                expectedIsColdWallet = false,
            ),
        )
    }

    @Nested
    inner class OnActivateClick {

        @ParameterizedTest
        @EnumSource(MoneyAccountCurrency::class)
        fun `GIVEN currency WHEN activate clicked THEN account issued for that currency`(
            currency: MoneyAccountCurrency,
        ) = runTest {
            // Arrange
            coEvery { issueMoneyAccountUseCase(USER_WALLET_ID, currency) } returns Unit.right()
            val activationModel = createModel(currency = currency)

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { issueMoneyAccountUseCase(USER_WALLET_ID, currency) }
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN issuing in progress WHEN activate clicked THEN progress shown`() = runTest {
            // Arrange
            val result = CompletableDeferred<Either<IssueMoneyAccountError, Unit>>()
            coEvery { issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } coAnswers { result.await() }
            val activationModel = createModel()

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            assertThat(activationModel.uiState.value.isActivationInProgress).isTrue()
            result.complete(Unit.right())
            advanceUntilIdle()
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN issuing in progress WHEN activate clicked again THEN issued once`() = runTest {
            // Arrange
            val result = CompletableDeferred<Either<IssueMoneyAccountError, Unit>>()
            coEvery { issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } coAnswers { result.await() }
            val activationModel = createModel()
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) }
            result.complete(Unit.right())
            advanceUntilIdle()
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN issuing succeeds WHEN activate clicked THEN sheet dismissed and success screen opened`() = runTest {
            // Arrange
            coEvery { issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD) } returns Unit.right()
            val activationModel = createModel()

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { callback.onActivationDismiss() }
            verify(exactly = 1) {
                router.push(
                    TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess(
                        product = TangemPayOnboardingFeatureEntry.TangemPayOnboardingSuccess.Product.MONEY_ACCOUNT_USD,
                    ),
                )
            }
            verify(exactly = 0) { uiMessageSender.send(any()) }
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN EUR issuing succeeds WHEN activate clicked THEN sheet dismissed and success screen not opened`() =
            runTest {
                // Arrange
                coEvery { issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.EUR) } returns Unit.right()
                val activationModel = createModel(currency = MoneyAccountCurrency.EUR)

                // Act
                activationModel.uiState.value.onActivateClick()
                advanceUntilIdle()

                // Assert
                verify(exactly = 1) { callback.onActivationDismiss() }
                verify(exactly = 0) { router.push(any(), any()) }
                activationModel.onDestroy()
            }

        @Test
        fun `GIVEN issuing fails WHEN activate clicked THEN progress hidden and error dialog shown`() = runTest {
            // Arrange
            coEvery {
                issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD)
            } returns IssueMoneyAccountError.Failed.left()
            val activationModel = createModel()

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            assertThat(activationModel.uiState.value.isActivationInProgress).isFalse()
            verify(exactly = 1) { uiMessageSender.send(any<DialogMessage>()) }
            verify(exactly = 0) { router.push(any(), any()) }
            verify(exactly = 0) { callback.onActivationDismiss() }
            activationModel.onDestroy()
        }

        @Test
        fun `GIVEN user cancelled WHEN activate clicked THEN progress hidden and no dialog`() = runTest {
            // Arrange
            coEvery {
                issueMoneyAccountUseCase(USER_WALLET_ID, MoneyAccountCurrency.USD)
            } returns IssueMoneyAccountError.UserCancelled.left()
            val activationModel = createModel()

            // Act
            activationModel.uiState.value.onActivateClick()
            advanceUntilIdle()

            // Assert
            assertThat(activationModel.uiState.value.isActivationInProgress).isFalse()
            verify(exactly = 0) { uiMessageSender.send(any()) }
            verify(exactly = 0) { router.push(any(), any()) }
            activationModel.onDestroy()
        }
    }

    @Test
    fun `GIVEN opened activation WHEN terms clicked THEN virtual account terms opened`() = runTest {
        // Arrange
        val activationModel = createModel()

        // Act
        activationModel.uiState.value.onTermsClick?.invoke()

        // Assert
        verify(exactly = 1) { urlOpener.openUrl(match { it.startsWith(TERMS_URL) }) }
        activationModel.onDestroy()
    }

    @Test
    fun `GIVEN EUR currency WHEN model created THEN terms notice hidden`() = runTest {
        // Arrange
        val activationModel = createModel(currency = MoneyAccountCurrency.EUR)

        // Act
        val onTermsClick = activationModel.uiState.value.onTermsClick

        // Assert
        assertThat(onTermsClick).isNull()
        activationModel.onDestroy()
    }

    @Test
    fun `GIVEN opened activation WHEN dismissed THEN dismiss callback invoked`() = runTest {
        // Arrange
        val activationModel = createModel()

        // Act
        activationModel.uiState.value.onDismiss()

        // Assert
        verify(exactly = 1) { callback.onActivationDismiss() }
        activationModel.onDestroy()
    }

    data class WalletModel(
        val name: String,
        val userWallet: Either<GetUserWalletError, UserWallet>,
        val expectedIsColdWallet: Boolean,
    ) {
        override fun toString(): String = name
    }

    data class CurrencyModel(
        val name: String,
        val currency: MoneyAccountCurrency,
        val isEurEnabled: Boolean,
        val expectedHeader: MoneyAccountActivationUM.HeaderUM,
        val expectedButtonText: TextReference,
    ) {
        override fun toString(): String = name
    }

    private fun TestScope.createModel(
        currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    ) = MoneyAccountActivationModel(
        paramsContainer = MutableParamsContainer(
            MoneyAccountActivationComponent.Params(
                userWalletId = USER_WALLET_ID,
                currency = currency,
                callback = callback,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        getUserWalletUseCase = getUserWalletUseCase,
        issueMoneyAccountUseCase = issueMoneyAccountUseCase,
        router = router,
        uiMessageSender = uiMessageSender,
        urlOpener = urlOpener,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
        offerAnalyticsSender = offerAnalyticsSender,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("0011")
        const val TERMS_URL =
            "https://209ac998-318c-47bf-9d28-3253dc0b1670.filesusr.com/ugd/58afc4_064f2e243c72419ca67e8850338d68aa.pdf"
    }
}