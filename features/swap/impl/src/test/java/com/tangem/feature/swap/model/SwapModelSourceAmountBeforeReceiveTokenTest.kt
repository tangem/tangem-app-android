package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.common.ui.account.AccountTitleUM
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.GetFeeError
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapPairLeast
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.models.SwapCardState
import com.tangem.feature.swap.models.SwapPermissionUM
import com.tangem.feature.swap.models.TransactionCardType
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.presentation.R
import com.tangem.features.commonfeatures.api.choosetoken.ChooseTokenResult
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelSourceAmountBeforeReceiveTokenTest : SwapModelTestBase() {

    private val wallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns userWalletId
    }
    private val fromStatus = swapCurrencyStatus(balance = BigDecimal("100"))
    private val provider = swapProvider(id = "changelly", type = ExchangeProviderType.CEX)

    @BeforeEach
    fun setUp() {
        setUpBase()
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to null)
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(fromStatus.status)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Right(emptyList<SwapPairLeast>())
        coEvery { swapInteractor.findProvidersForPairWithCheck(any(), any(), any()) } returns listOf(provider)
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any()) } returns
            mapOf(provider to quotesLoadedState(provider))
    }

    @Nested
    inner class ToggleEnabled {

        @BeforeEach
        fun enableToggle() {
            every { swapFeatureToggles.isSwapFromAmountBeforeToEnabled } returns true
        }

        @Test
        fun `GIVEN amount entered WHEN pair is unsupported THEN FROM amount remains`() = runTest {
            // Arrange
            coEvery { swapInteractor.findProvidersForPairWithCheck(any(), any(), any()) } returns emptyList()
            coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            advanceUntilIdle()

            // Act
            model.enterAmount("5")
            runCurrent()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()

            // Assert
            assertThat(model.sendCard().amountField?.value).isEqualTo("5")
            coEvery { swapInteractor.findProvidersForPairWithCheck(any(), any(), any()) } returns listOf(provider)
            val supportedTo = mockk<CryptoCurrencyStatus>(relaxed = true)
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(supportedTo))
            runCurrent()
            coVerify(exactly = 1) {
                swapInteractor.findBestQuote(any(), match { it.status == supportedTo }, any(), "5", any())
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN insufficient balance WHEN TO is selected THEN error remains`() = runTest {
            // Arrange
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            advanceUntilIdle()
            val pair = CompletableDeferred<Unit>()
            coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers {
                pair.await()
                Either.Right(emptyList<SwapPairLeast>())
            }

            // Act
            model.enterAmount("150")
            runCurrent()
            assertThat(model.sendInput().inputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()

            // Assert
            assertThat(model.sendInput().inputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
            model.onDestroy()
        }

        @Test
        fun `GIVEN below-minimum amount lost its warning WHEN TO is selected THEN minimum is validated again`() =
            runTest {
                // Arrange
                val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
                advanceUntilIdle()
                model.enterAmount("5")
                runCurrent()
                coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(BigDecimal.TEN)

                // Act
                model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
                runCurrent()

                // Assert
                assertThat(model.sendInput().inputError).isEqualTo(TransactionCardType.InputError.WrongAmount)
                model.onDestroy()
            }

        @Test
        fun `GIVEN TO not chosen WHEN screen opens THEN receive card is fully clickable`() = runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.isReceiveCardFullyClickable).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN TO not chosen WHEN screen opens THEN FROM amount input is enabled`() = runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.sendInput().isEnabled).isTrue()
            model.onDestroy()
        }

        @Test
        fun `GIVEN amount entered before TO WHEN TO chosen THEN amount kept and quoted`() = runTest {
            // Arrange
            val model = createModel()
            advanceUntilIdle()
            val toStatus = mockk<CryptoCurrencyStatus>(relaxed = true)

            // Act
            model.enterAmount("5")
            advanceUntilIdle()
            coVerify(exactly = 0) { swapInteractor.findBestQuote(any(), any(), any(), any(), any()) }
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(toStatus))
            advanceUntilIdle()

            // Assert
            assertThat(model.sendCard().amountField?.value).isEqualTo("5")
            coVerify(exactly = 1) {
                swapInteractor.findBestQuote(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = match { it.status == toStatus },
                    providers = any(),
                    amountToSwap = "5",
                    reduceBalanceBy = any(),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN quote received WHEN TO changed THEN amount kept and re-quoted for the new pair`() = runTest {
            // Arrange
            val model = createModel()
            advanceUntilIdle()
            val firstToStatus = mockk<CryptoCurrencyStatus>(relaxed = true)
            val secondToStatus = mockk<CryptoCurrencyStatus>(relaxed = true)
            model.enterAmount("5")
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstToStatus))
            advanceUntilIdle()

            // Act
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondToStatus))
            advanceUntilIdle()

            // Assert
            assertThat(model.sendCard().amountField?.value).isEqualTo("5")
            assertThat(model.dataState.toSwapCurrencyStatus?.status).isEqualTo(secondToStatus)
            coVerify(exactly = 1) {
                swapInteractor.findBestQuote(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = match { it.status == secondToStatus },
                    providers = any(),
                    amountToSwap = "5",
                    reduceBalanceBy = any(),
                )
            }
            model.onDestroy()
        }

        @Test
        fun `GIVEN amount typed during minimum lookup WHEN TO chosen meanwhile THEN amount quoted for chosen TO`() =
            runTest {
                // Arrange
                val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
                advanceUntilIdle()
                val toStatus = mockk<CryptoCurrencyStatus>(relaxed = true)
                val minimumLoaded = CompletableDeferred<Unit>()
                coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } coAnswers {
                    minimumLoaded.await()
                    Either.Right(null)
                }

                // Act
                model.enterAmount("5")
                model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(toStatus))
                runCurrent()
                minimumLoaded.complete(Unit)
                advanceTimeBy(DEBOUNCE_MS + 1)
                runCurrent()

                // Assert
                coVerify(exactly = 1) {
                    swapInteractor.findBestQuote(any(), match { it.status == toStatus }, any(), "5", any())
                }
                model.onDestroy()
            }

        @Test
        fun `GIVEN TO not chosen and balance 100 WHEN 150 entered THEN insufficient funds shown without a quote`() =
            runTest {
                // Arrange
                val model = createModel()
                advanceUntilIdle()

                // Act
                model.enterAmount("150")
                advanceUntilIdle()

                // Assert
                val input = model.sendInput()
                assertThat(input.inputError).isEqualTo(TransactionCardType.InputError.InsufficientFunds)
                assertThat(input.accountTitleUM).isEqualTo(
                    AccountTitleUM.Text(TextReference.Res(R.string.swapping_insufficient_funds)),
                )
                assertThat(model.uiState.swapButton.isEnabled).isFalse()
                assertThat(model.uiState.isInsufficientFunds).isFalse()
                coVerify(exactly = 0) { swapInteractor.findBestQuote(any(), any(), any(), any(), any()) }
                model.onDestroy()
            }

        @Test
        fun `GIVEN TO not chosen and balance 100 WHEN 50 entered THEN no input error`() = runTest {
            // Arrange
            val model = createModel()
            advanceUntilIdle()

            // Act
            model.enterAmount("50")
            advanceUntilIdle()

            // Assert
            assertThat(model.sendInput().inputError).isEqualTo(TransactionCardType.InputError.Empty)
            model.onDestroy()
        }

        @Test
        fun `GIVEN account flow WHEN screen opens THEN input stays disabled and TO card is not fully clickable`() =
            runTest {
                // Act
                val model = createModel(accountFlow = AccountFlow.TopUp)
                advanceUntilIdle()

                // Assert
                assertThat(model.sendInput().isEnabled).isFalse()
                assertThat(model.uiState.isReceiveCardFullyClickable).isFalse()
                model.onDestroy()
            }
    }

    @Nested
    inner class ToggleDisabled {

        @BeforeEach
        fun disableToggle() {
            every { swapFeatureToggles.isSwapFromAmountBeforeToEnabled } returns false
        }

        @Test
        fun `GIVEN TO not chosen WHEN screen opens THEN FROM amount input is disabled`() = runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.sendInput().isEnabled).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN TO not chosen WHEN screen opens THEN receive card is not fully clickable`() = runTest {
            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.isReceiveCardFullyClickable).isFalse()
            model.onDestroy()
        }

        @Test
        fun `GIVEN TO not chosen and balance 100 WHEN 150 entered THEN no input error`() = runTest {
            // Arrange
            val model = createModel()
            advanceUntilIdle()

            // Act
            model.enterAmount("150")
            advanceUntilIdle()

            // Assert
            assertThat(model.sendInput().inputError).isEqualTo(TransactionCardType.InputError.Empty)
            model.onDestroy()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 1_000L
        const val QUOTE_POLLING_MS = 10_000L
    }

    private fun SwapModel.sendCard(): SwapCardState.SwapCardData = uiState.sendCardData as SwapCardState.SwapCardData

    private fun SwapModel.sendInput(): TransactionCardType.Inputtable =
        sendCard().type as TransactionCardType.Inputtable

    private fun SwapModel.enterAmount(value: String) {
        sendCard().amountField!!.onValueChange(value)
    }

    private fun swapCurrencyStatus(balance: BigDecimal): SwapCurrencyStatus {
        val currency: CryptoCurrency = mockk(relaxed = true) {
            every { symbol } returns "ETH"
            every { decimals } returns 18
        }
        val value: CryptoCurrencyStatus.Value = mockk(relaxed = true) {
            every { amount } returns balance
            every { fiatRate } returns BigDecimal.ONE
        }
        return SwapCurrencyStatus(
            userWallet = wallet,
            status = CryptoCurrencyStatus(currency = currency, value = value),
            account = Account.Personal.createMainAccount(userWalletId),
        )
    }

    private fun chooseTokenResult(status: CryptoCurrencyStatus): ChooseTokenResult = ChooseTokenResult(
        currency = status,
        account = mockk<AccountStatus.Personal>(relaxed = true) {
            every { account } returns Account.Personal.createMainAccount(userWalletId)
        },
        wallet = wallet,
    )
}