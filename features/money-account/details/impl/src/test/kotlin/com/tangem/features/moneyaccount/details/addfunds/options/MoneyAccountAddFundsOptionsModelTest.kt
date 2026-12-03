package com.tangem.features.moneyaccount.details.addfunds.options

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.analytics.MoneyAccountAnalyticsEvents
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.moneyaccount.usecase.GetBankDetailsUseCase
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.BankDetails
import com.tangem.features.moneyaccount.details.impl.R
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.test.mock.tangempay.MockBankCredentials
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class MoneyAccountAddFundsOptionsModelTest {

    private val userWalletId = UserWalletId("1234567890ABCDEF")

    private val listener: MoneyAccountAddFundsOptionsListener = mockk(relaxed = true)
    private val analytics: AnalyticsEventHandler = mockk(relaxed = true)
    private val getBankDetailsUseCase: GetBankDetailsUseCase = mockk()
    private val moneyAccountFeatureToggles: MoneyAccountFeatureToggles = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(listener, analytics, getBankDetailsUseCase, moneyAccountFeatureToggles)
        every { moneyAccountFeatureToggles.isMxnEnabled } returns false
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns false
    }

    @Test
    fun `GIVEN options sheet WHEN model created THEN add funds screen opened event sent`() = runTest {
        // Act
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Assert
        verify(exactly = 1) { analytics.send(MoneyAccountAnalyticsEvents.AddFundsScreenOpened()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideMethodModels")
    fun `GIVEN option WHEN clicked THEN its add funds method reported`(model: MethodModel) = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
            details(listOf(CREDENTIALS))
        val optionsModel = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        optionsModel.option(model.title).onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                    method = model.expectedMethod,
                    currency = model.expectedCurrency,
                ),
            )
        }
        optionsModel.onDestroy()
    }

    @Test
    fun `GIVEN MXN toggle and prefetch in flight WHEN bank option clicked THEN method sent with currency once loaded`() =
        runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isMxnEnabled } returns true
            val pending = CompletableDeferred<Either<TangemPayApiError, List<BankCredentials>>>()
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } coAnswers {
                pending.await().toDetails()
            }
            val model = createModel(depositAddress = DEPOSIT_ADDRESS)
            model.bankOption().onClick?.invoke()
            verify(exactly = 0) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsMethodSelected>()) }

            // Act
            pending.complete(listOf(CREDENTIALS).right())
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                        method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                        currency = MoneyAccountAnalyticsEvents.DepositCurrency.USD,
                    ),
                )
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN MXN toggle and failed prefetch WHEN bank option clicked and reload succeeds THEN method has currency`() =
        runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isMxnEnabled } returns true
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returnsMany listOf(
                TangemPayApiError.ServerUnavailable.left(),
                details(listOf(MockBankCredentials.speiBankCredentials())),
            )
            val model = createModel(depositAddress = DEPOSIT_ADDRESS)
            advanceUntilIdle()

            // Act
            model.bankOption().onClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                        method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                        currency = MoneyAccountAnalyticsEvents.DepositCurrency.MXN,
                    ),
                )
            }
            model.onDestroy()
        }

    @ParameterizedTest
    @MethodSource("provideBankCurrencyModels")
    fun `GIVEN MXN toggle WHEN bank option clicked THEN currency reported only when the routes have one`(
        model: BankCurrencyModel,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
            model.credentials.toDetails()
        val optionsModel = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Act
        optionsModel.bankOption().onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                    method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                    currency = model.expectedCurrency,
                ),
            )
        }
        optionsModel.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN deposit address WHEN model created THEN the options it allows are shown`(model: OptionsModel) =
        runTest {
            // Act
            val optionsModel = createModel(depositAddress = model.depositAddress)

            // Assert
            assertThat(optionsModel.uiState.value.items.map { it.title })
                .containsExactlyElementsIn(model.expectedTitles)
                .inOrder()
            optionsModel.onDestroy()
        }

    @Test
    fun `GIVEN swap option WHEN clicked THEN listener notified`() = runTest {
        // Arrange
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.uiState.value.items.first { it.title == resourceReference(R.string.tangempay_topup_swap_title) }
            .onClick?.invoke()

        // Assert
        verify(exactly = 1) { listener.onSwapClick() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN receive option WHEN clicked THEN listener receives the deposit address`() = runTest {
        // Arrange
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.receiveOption().onClick?.invoke()

        // Assert
        verify(exactly = 1) { listener.onReceiveClick(DEPOSIT_ADDRESS) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN credentials load WHEN bank option clicked THEN listener receives them`() = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
            details(listOf(CREDENTIALS))
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.bankOption().onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankDetailsLoaded(listOf(CREDENTIALS)) }
        verify(exactly = 0) { listener.onBankingDetailsLoadFailed() }
        model.onDestroy()
    }

    @Test
    fun `GIVEN MXN toggle off WHEN model created THEN credentials not requested`() = runTest {
        // Act
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideBankDescriptionModels")
    fun `GIVEN MXN toggle WHEN model created THEN bank option names the rails of the prefetched routes`(
        model: BankDescriptionModel,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
            model.credentials.toDetails()

        // Act
        val optionsModel = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Assert
        assertThat(optionsModel.bankOption().description).isEqualTo(model.expectedDescription)
        coVerify(exactly = 1) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
        optionsModel.onDestroy()
    }

    @Test
    fun `GIVEN MXN toggle and prefetched routes WHEN bank option clicked THEN no new request`() =
        runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isMxnEnabled } returns true
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns details(ROUTES)
            val model = createModel(depositAddress = DEPOSIT_ADDRESS)
            advanceUntilIdle()

            // Act
            model.bankOption().onClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { listener.onBankDetailsLoaded(ROUTES) }
            coVerify(exactly = 1) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN MXN toggle and prefetch in flight WHEN bank option clicked THEN it waits for the prefetch`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        val pending = CompletableDeferred<Either<TangemPayApiError, List<BankCredentials>>>()
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } coAnswers {
            pending.await().toDetails()
        }
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Act
        model.bankOption().onClick?.invoke()
        advanceUntilIdle()
        val loadingOption = model.bankOption()
        pending.complete(ROUTES.right())
        advanceUntilIdle()

        // Assert
        assertThat(loadingOption.isLoading).isTrue()
        assertThat(model.bankOption().isLoading).isTrue()
        verify(exactly = 1) { listener.onBankDetailsLoaded(ROUTES) }
        coVerify(exactly = 1) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN MXN toggle and every request fails WHEN bank option clicked THEN failure reported and loading reset`() =
        runTest {
            // Arrange
            every { moneyAccountFeatureToggles.isMxnEnabled } returns true
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
                TangemPayApiError.ServerUnavailable.left()
            val model = createModel(depositAddress = DEPOSIT_ADDRESS)
            advanceUntilIdle()

            // Act
            model.bankOption().onClick?.invoke()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { listener.onBankingDetailsLoadFailed() }
            verify(exactly = 0) { listener.onBankDetailsLoaded(any()) }
            assertThat(model.bankOption().isLoading).isFalse()
            coVerify(exactly = 2) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN MXN toggle and failed prefetch WHEN bank option clicked THEN routes requested again`() = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returnsMany listOf(
            TangemPayApiError.ServerUnavailable.left(),
            details(ROUTES),
        )
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Act
        model.bankOption().onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankDetailsLoaded(ROUTES) }
        coVerify(exactly = 2) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN credentials fail WHEN bank option clicked THEN listener notified and loading reset`() = runTest {
        // Arrange
        coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } returns
            TangemPayApiError.ServerUnavailable.left()
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.bankOption().onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankingDetailsLoadFailed() }
        verify(exactly = 0) { listener.onBankDetailsLoaded(any()) }
        assertThat(model.bankOption().isLoading).isFalse()
        assertThat(model.bankOption().onClick).isNotNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN credentials in flight WHEN bank option tapped twice THEN one request and one method event sent`() =
        runTest {
            // Arrange
            val pending = CompletableDeferred<Either<TangemPayApiError, List<BankCredentials>>>()
            coEvery { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) } coAnswers {
                pending.await().toDetails()
            }
            val model = createModel(depositAddress = DEPOSIT_ADDRESS)
            val onBankClick = requireNotNull(model.bankOption().onClick)

            // Act
            onBankClick()
            onBankClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.bankOption().isLoading).isTrue()
            assertThat(model.bankOption().onClick).isNull()
            coVerify(exactly = 1) { getBankDetailsUseCase(userWalletId, TangemPayProduct.BANKING_ACCOUNT) }
            verify(exactly = 1) {
                analytics.send(
                    MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                        method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                        currency = null,
                    ),
                )
            }
            pending.complete(listOf(CREDENTIALS).right())
            advanceUntilIdle()
            model.onDestroy()
        }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `GIVEN screen loading toggle WHEN bank option clicked THEN details opened without loading them`(
        isMxnEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns true
        every { moneyAccountFeatureToggles.isMxnEnabled } returns isMxnEnabled
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.bankOption().onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankDetailsClick(TangemPayProduct.BANKING_ACCOUNT) }
        verify(exactly = 0) { listener.onBankDetailsLoaded(any()) }
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                    method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                    currency = null,
                ),
            )
        }
        verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsMethodSelected>()) }
        coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        assertThat(model.bankOption().isLoading).isFalse()
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideScreenLoadingDescriptionModels")
    fun `GIVEN screen loading toggle WHEN model created THEN bank option named by MXN toggle without a request`(
        model: ScreenLoadingDescriptionModel,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns true
        every { moneyAccountFeatureToggles.isMxnEnabled } returns model.isMxnEnabled

        // Act
        val optionsModel = createModel(depositAddress = DEPOSIT_ADDRESS)
        advanceUntilIdle()

        // Assert
        assertThat(optionsModel.bankOption().description).isEqualTo(model.expectedDescription)
        coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        optionsModel.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideEurOptionsModels")
    fun `GIVEN EUR account WHEN model created THEN the options it allows carry the EUR descriptions`(
        model: EurOptionsModel,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns true

        // Act
        val optionsModel = createModel(depositAddress = model.depositAddress, product = EUR_PRODUCT)

        // Assert
        assertThat(optionsModel.uiState.value.items.map { it.title to it.description })
            .containsExactlyElementsIn(model.expectedOptions)
            .inOrder()
        optionsModel.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `GIVEN EUR account and MXN toggle WHEN model created THEN bank routes not prefetched`(
        isBankDetailsScreenLoadingEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns isBankDetailsScreenLoadingEnabled

        // Act
        val model = createModel(depositAddress = DEPOSIT_ADDRESS, product = EUR_PRODUCT)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        model.onDestroy()
    }

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `GIVEN EUR account WHEN bank option clicked THEN EUR details opened to load and EUR method reported`(
        isBankDetailsScreenLoadingEnabled: Boolean,
    ) = runTest {
        // Arrange
        every { moneyAccountFeatureToggles.isMxnEnabled } returns true
        every { moneyAccountFeatureToggles.isBankDetailsScreenLoadingEnabled } returns isBankDetailsScreenLoadingEnabled
        val model = createModel(depositAddress = null, product = EUR_PRODUCT)

        // Act
        model.option(resourceReference(R.string.tangempay_topup_bank_transfer_title)).onClick?.invoke()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { listener.onBankDetailsClick(EUR_PRODUCT) }
        verify(exactly = 0) { listener.onBankDetailsLoaded(any()) }
        verify(exactly = 1) {
            analytics.send(
                MoneyAccountAnalyticsEvents.AddFundsMethodSelected(
                    method = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
                    currency = MoneyAccountAnalyticsEvents.DepositCurrency.EUR,
                ),
            )
        }
        verify(exactly = 1) { analytics.send(ofType<MoneyAccountAnalyticsEvents.AddFundsMethodSelected>()) }
        coVerify(exactly = 0) { getBankDetailsUseCase(any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN model WHEN dismissed THEN listener notified`() = runTest {
        // Arrange
        val model = createModel(depositAddress = DEPOSIT_ADDRESS)

        // Act
        model.onDismiss()

        // Assert
        verify(exactly = 1) { listener.onDismissAddFunds() }
        model.onDestroy()
    }

    private fun provideTestModels() = listOf(
        OptionsModel(
            depositAddress = DEPOSIT_ADDRESS,
            expectedTitles = listOf(
                resourceReference(R.string.tangempay_topup_swap_title),
                resourceReference(R.string.tangempay_topup_receive_title),
                resourceReference(R.string.tangempay_topup_bank_transfer_title),
            ),
        ),
        OptionsModel(
            depositAddress = null,
            expectedTitles = listOf(resourceReference(R.string.tangempay_topup_bank_transfer_title)),
        ),
    )

    private fun provideBankDescriptionModels() = listOf(
        BankDescriptionModel(
            credentials = ROUTES.right(),
            expectedDescription = resourceReference(R.string.money_account_add_funds_bank_description),
        ),
        BankDescriptionModel(
            credentials = listOf(CREDENTIALS).right(),
            expectedDescription = resourceReference(R.string.tangempay_topup_bank_transfer_body),
        ),
        BankDescriptionModel(
            credentials = TangemPayApiError.ServerUnavailable.left(),
            expectedDescription = resourceReference(R.string.tangempay_topup_bank_transfer_body),
        ),
    )

    private fun provideScreenLoadingDescriptionModels() = listOf(
        ScreenLoadingDescriptionModel(
            isMxnEnabled = true,
            expectedDescription = resourceReference(R.string.money_account_add_funds_bank_description),
        ),
        ScreenLoadingDescriptionModel(
            isMxnEnabled = false,
            expectedDescription = resourceReference(R.string.tangempay_topup_bank_transfer_body),
        ),
    )

    private fun provideEurOptionsModels() = listOf(
        EurOptionsModel(
            depositAddress = DEPOSIT_ADDRESS,
            expectedOptions = listOf(
                resourceReference(R.string.tangempay_topup_swap_title) to
                    resourceReference(R.string.money_account_add_funds_eur_swap_description),
                resourceReference(R.string.tangempay_topup_receive_title) to
                    resourceReference(R.string.money_account_add_funds_eur_receive_description),
                resourceReference(R.string.tangempay_topup_bank_transfer_title) to
                    resourceReference(R.string.money_account_add_funds_eur_bank_description),
            ),
        ),
        EurOptionsModel(
            depositAddress = null,
            expectedOptions = listOf(
                resourceReference(R.string.tangempay_topup_bank_transfer_title) to
                    resourceReference(R.string.money_account_add_funds_eur_bank_description),
            ),
        ),
    )

    data class EurOptionsModel(
        val depositAddress: String?,
        val expectedOptions: List<Pair<TextReference, TextReference>>,
    )

    data class ScreenLoadingDescriptionModel(val isMxnEnabled: Boolean, val expectedDescription: TextReference)

    data class OptionsModel(val depositAddress: String?, val expectedTitles: List<TextReference>)

    private fun provideMethodModels() = listOf(
        MethodModel(
            title = resourceReference(R.string.tangempay_topup_swap_title),
            expectedMethod = MoneyAccountAnalyticsEvents.AddFundsMethod.WALLET,
            expectedCurrency = null,
        ),
        MethodModel(
            title = resourceReference(R.string.tangempay_topup_receive_title),
            expectedMethod = MoneyAccountAnalyticsEvents.AddFundsMethod.EXTERNAL_WALLET,
            expectedCurrency = null,
        ),
        MethodModel(
            title = resourceReference(R.string.tangempay_topup_bank_transfer_title),
            expectedMethod = MoneyAccountAnalyticsEvents.AddFundsMethod.BANK_TRANSFER,
            expectedCurrency = null,
        ),
    )

    data class MethodModel(
        val title: TextReference,
        val expectedMethod: MoneyAccountAnalyticsEvents.AddFundsMethod,
        val expectedCurrency: MoneyAccountAnalyticsEvents.DepositCurrency?,
    )

    private fun provideBankCurrencyModels() = listOf(
        BankCurrencyModel(
            credentials = listOf(CREDENTIALS).right(),
            expectedCurrency = MoneyAccountAnalyticsEvents.DepositCurrency.USD,
        ),
        BankCurrencyModel(
            credentials = listOf(MockBankCredentials.speiBankCredentials()).right(),
            expectedCurrency = MoneyAccountAnalyticsEvents.DepositCurrency.MXN,
        ),
        BankCurrencyModel(credentials = ROUTES.right(), expectedCurrency = null),
        BankCurrencyModel(credentials = TangemPayApiError.ServerUnavailable.left(), expectedCurrency = null),
    )

    data class BankCurrencyModel(
        val credentials: Either<TangemPayApiError, List<BankCredentials>>,
        val expectedCurrency: MoneyAccountAnalyticsEvents.DepositCurrency?,
    )

    private fun MoneyAccountAddFundsOptionsModel.option(title: TextReference) = uiState.value.items.first {
        it.title == title
    }

    data class BankDescriptionModel(
        val credentials: Either<TangemPayApiError, List<BankCredentials>>,
        val expectedDescription: TextReference,
    )

    private fun MoneyAccountAddFundsOptionsModel.receiveOption() = uiState.value.items.first {
        it.title == resourceReference(R.string.tangempay_topup_receive_title)
    }

    private fun MoneyAccountAddFundsOptionsModel.bankOption() = uiState.value.items.first {
        it.title == resourceReference(R.string.tangempay_topup_bank_transfer_title)
    }

    private fun TestScope.createModel(
        depositAddress: String?,
        product: TangemPayProduct = TangemPayProduct.BANKING_ACCOUNT,
    ) = MoneyAccountAddFundsOptionsModel(
        paramsContainer = MutableParamsContainer(
            MoneyAccountAddFundsOptionsComponent.Params(
                userWalletId = userWalletId,
                depositAddress = depositAddress,
                product = product,
                listener = listener,
            ),
        ),
        dispatchers = createTestingCoroutineDispatcherProvider(),
        analytics = analytics,
        getBankDetailsUseCase = getBankDetailsUseCase,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
    )

    private fun details(credentials: List<BankCredentials>) =
        BankDetails(credentials = credentials, onrampFees = null).right()

    private fun Either<TangemPayApiError, List<BankCredentials>>.toDetails() =
        map { credentials -> BankDetails(credentials = credentials, onrampFees = null) }

    private companion object {
        const val DEPOSIT_ADDRESS = "0xdeposit"

        val EUR_PRODUCT = TangemPayProduct.BANKING_ACCOUNT_EUR

        val CREDENTIALS = MockBankCredentials.bankCredentials()
        val ROUTES = listOf(CREDENTIALS, MockBankCredentials.speiBankCredentials())
    }
}