package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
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
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class SwapModelStaleResultsTest : SwapModelTestBase() {

    private val wallet: UserWallet.Cold = mockk(relaxed = true) {
        every { walletId } returns userWalletId
    }
    private val fromStatus = swapCurrencyStatus(balance = BigDecimal("100"))
    private val provider = swapProvider(id = "changelly", type = ExchangeProviderType.CEX)

    @BeforeEach
    fun setUp() {
        setUpBase()
        every { swapFeatureToggles.isSwapFromAmountBeforeToEnabled } returns true
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to null)
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(fromStatus.status)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Right(emptyList<SwapPairLeast>())
        coEvery { swapInteractor.findProvidersForPairWithCheck(any(), any(), any()) } returns listOf(provider)
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any()) } returns
            mapOf(provider to quotesLoadedState(provider))
    }

    @Test
    fun `GIVEN two edits WHEN first lookup finishes last THEN latest amount remains`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        advanceUntilIdle()
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
        runCurrent()
        val first = CompletableDeferred<Unit>()
        var calls = 0
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } coAnswers {
            if (calls++ == 0) {
                first.await()
                Either.Right(BigDecimal.TEN)
            } else {
                Either.Right(null)
            }
        }

        // Act
        model.enterAmount("1")
        runCurrent()
        model.enterAmount("12")
        runCurrent()
        first.complete(Unit)
        runCurrent()

        // Assert
        assertThat(model.sendCard().amountField?.value).isEqualTo("12")
        model.onDestroy()
    }

    @Test
    fun `GIVEN changed TO WHEN screen resumes during pair lookup THEN quote waits`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        advanceUntilIdle()
        val firstTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        val secondTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstTo))
        runCurrent()
        model.enterAmount("5")
        advanceTimeBy(DEBOUNCE_MS + 1)
        runCurrent()
        val pair = CompletableDeferred<Unit>()
        coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers {
            pair.await()
            Either.Right(emptyList<SwapPairLeast>())
        }

        // Act
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondTo))
        runCurrent()
        model.onStart()
        runCurrent()

        // Assert
        coVerify(exactly = 0) {
            swapInteractor.findBestQuote(any(), match { it.status == secondTo }, any(), "5", any())
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN coin picked for the fee WHEN TO changes THEN the pick is dropped`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        advanceUntilIdle()
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
        runCurrent()
        model.dataState = model.dataState.copy(
            lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
        )
        model.feeSelectorRepository.onResult(
            mockk<FeeSelectorUM.Content>(relaxed = true) {
                every { feeExtraInfo.isFeeTokenSelectedByUser } returns true
                every { feeExtraInfo.sponsoredFee.isSmartGasPickedByUser } returns false
            },
        )
        val pickBeforeChange = model.feeSelectorRepository.isSmartGasPicked

        // Act
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
        runCurrent()

        // Assert
        assertThat(pickBeforeChange).isEqualTo(false)
        assertThat(model.feeSelectorRepository.isSmartGasPicked).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN pending edit WHEN source balance refreshes THEN edit remains`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        advanceUntilIdle()
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
        runCurrent()
        val minimumLoaded = CompletableDeferred<Unit>()
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } coAnswers {
            minimumLoaded.await()
            Either.Right(null)
        }

        // Act
        model.enterAmount("5")
        runCurrent()
        val source = model.dataState.fromSwapCurrencyStatus!!
        val value = swapCurrencyStatus(BigDecimal("101")).status.value
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = source.copy(status = source.status.copy(value = value)),
        )
        minimumLoaded.complete(Unit)
        runCurrent()

        // Assert
        assertThat(model.sendCard().amountField?.value).isEqualTo("5")
        model.onDestroy()
    }

    @Test
    fun `GIVEN old quote processing WHEN TO changes THEN new receive card remains`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        advanceUntilIdle()
        val firstTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        val secondTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        every { secondTo.currency.symbol } returns "NEW"
        val result = quotesLoadedState(provider)
        every { result.toTokenInfo.swapCurrencyStatus.currency.symbol } returns "OLD"
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any()) } returns
            mapOf(provider to result)
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        coEvery { router.contains(any()) } coAnswers {
            entered.complete(Unit)
            finish.await()
            false
        }

        // Act
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstTo))
        runCurrent()
        model.enterAmount("5")
        advanceTimeBy(DEBOUNCE_MS + 1)
        runCurrent()
        assertThat(entered.isCompleted).isTrue()
        val pair = CompletableDeferred<Unit>()
        coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers {
            pair.await()
            Either.Right(emptyList<SwapPairLeast>())
        }
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondTo))
        runCurrent()
        assertThat(model.dataState.toSwapCurrencyStatus?.status).isEqualTo(secondTo)
        finish.complete(Unit)
        runCurrent()

        // Assert
        val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
        assertThat(receiveCard.tokenSymbol).isEqualTo(TextReference.Str("NEW"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN active quote WHEN TO changes THEN polling switches pairs`() =
        runTest {
            // Arrange
                val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            advanceUntilIdle()
            val firstToStatus = mockk<CryptoCurrencyStatus>(relaxed = true)
            val secondToStatus = mockk<CryptoCurrencyStatus>(relaxed = true)
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstToStatus))
            advanceUntilIdle()
            model.enterAmount("5")
            advanceTimeBy(DEBOUNCE_MS + 1)
            runCurrent()
            val secondPairLoaded = CompletableDeferred<Unit>()
            coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers {
                secondPairLoaded.await()
                Either.Right(emptyList<SwapPairLeast>())
            }

            // Act
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondToStatus))
            advanceTimeBy(QUOTE_POLLING_MS * 2)
            runCurrent()
            secondPairLoaded.complete(Unit)
            runCurrent()

            // Assert
            coVerify(exactly = 1) {
                swapInteractor.findBestQuote(any(), match { it.status == firstToStatus }, any(), any(), any())
            }
            coVerify(exactly = 1) {
                swapInteractor.findBestQuote(any(), match { it.status == secondToStatus }, any(), "5", any())
            }
            model.onDestroy()
        }

    @Test
    fun `GIVEN TO changes WHEN old approval fee fails THEN the error is ignored`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        val firstTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        val secondTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstTo))
        runCurrent()
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
        )
        val newPair = CompletableDeferred<Either<Nothing, List<SwapPairLeast>>>()
        coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers { newPair.await() }
        val oldFeeError = FeeSelectorUM.Error(
            error = GetFeeError.EstimateOverrideError(
                blockchain = "ethereum",
                tokenSymbol = "USDT",
                rpcProvider = "infura",
                error = "execution reverted",
            ),
            isHidden = false,
        )

        // Act
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondTo))
        runCurrent()
        val feeState = model.feeSelectorRepository.state.value
        model.feeSelectorRepository.onResult(oldFeeError)
        runCurrent()

        // Assert
        assertThat(model.feeSelectorRepository.state.value).isEqualTo(feeState)
        assertThat(model.dataState.lastLoadedSwapStates).isEmpty()
        assertThat(model.dataState.toSwapCurrencyStatus?.status).isEqualTo(secondTo)
        model.onDestroy()
    }

    @Test
    fun `GIVEN pending fee patch WHEN TO changes THEN the old quote stays discarded`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        val firstTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        val secondTo = mockk<CryptoCurrencyStatus>(relaxed = true)
        every { secondTo.currency.symbol } returns "NEW"
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(firstTo))
        runCurrent()
        val oldQuote = quotesLoadedState(provider)
        every { oldQuote.toTokenInfo.swapCurrencyStatus.currency.symbol } returns "OLD"
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to oldQuote),
        )
        val fee = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }
        val feePatch = CompletableDeferred<Unit>()
        coEvery { swapInteractor.applySwapFee(oldQuote, any(), any()) } coAnswers {
            feePatch.await()
            oldQuote
        }
        val newPair = CompletableDeferred<Either<Nothing, List<SwapPairLeast>>>()
        coEvery { swapInteractor.getPair(any(), any(), any()) } coAnswers { newPair.await() }

        // Act
        model.feeSelectorRepository.onResult(fee)
        runCurrent()
        coVerify(exactly = 1) { swapInteractor.applySwapFee(oldQuote, any(), any()) }
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(secondTo))
        runCurrent()
        feePatch.complete(Unit)
        runCurrent()

        // Assert
        assertThat(model.dataState.lastLoadedSwapStates).isEmpty()
        val receiveCard = model.uiState.receiveCardData as SwapCardState.SwapCardData
        assertThat(receiveCard.tokenSymbol).isEqualTo(TextReference.Str("NEW"))
        model.onDestroy()
    }

    @Test
    fun `GIVEN amount changes WHEN old fee arrives during quote loading THEN the old quote stays discarded`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        val to = mockk<CryptoCurrencyStatus>(relaxed = true)
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(to))
        runCurrent()
        val oldQuote = quotesLoadedState(provider)
        model.dataState = model.dataState.copy(
            amount = "5",
            selectedProvider = provider,
            lastLoadedSwapStates = mapOf(provider to oldQuote),
        )
        val newQuote = CompletableDeferred<Map<SwapProvider, SwapState>>()
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), "10", any()) } coAnswers { newQuote.await() }
        val fee = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }

        model.uiState = model.uiState.copy(
            providerState = mockk<ProviderState.Content>(relaxed = true),
            permissionUM = SwapPermissionUM.PermissionRequired(false, "spender"),
            notifications = persistentListOf(mockk(relaxed = true)),
        )

        // Act
        model.enterAmount("10")
        val duringDebounce = model.uiState
        advanceTimeBy(DEBOUNCE_MS + 1)
        runCurrent()
        model.feeSelectorRepository.onResult(fee)
        runCurrent()

        // Assert
        assertThat(duringDebounce.providerState).isInstanceOf(ProviderState.Loading::class.java)
        assertThat(duringDebounce.permissionUM).isEqualTo(SwapPermissionUM.Empty)
        assertThat(duringDebounce.notifications).isEmpty()
        assertThat(model.dataState.amount).isEqualTo("10")
        assertThat(model.dataState.lastLoadedSwapStates).isEmpty()
        assertThat(model.uiState.swapButton.isEnabled).isFalse()
        coVerify(exactly = 0) { swapInteractor.applySwapFee(oldQuote, any(), any()) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN amount edited WHEN old selector reports a fee after the new quote loaded THEN the new quote is untouched`() =
        runTest {
            // Arrange
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()
            val oldSelectorRepository = model.createFeeSelectorRepository()
            val staleFee = mockk<FeeSelectorUM.Content>(relaxed = true) {
                every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
            }

            // Act
            model.enterAmount("10")
            advanceTimeBy(DEBOUNCE_MS + 1)
            runCurrent()
            oldSelectorRepository.onResult(staleFee)
            runCurrent()

            // Assert
            assertThat(model.feeSelectorRepository.state.value).isNotSameInstanceAs(staleFee)
            coVerify(exactly = 0) { swapInteractor.applySwapFee(any(), any(), any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN transfer pair WHEN amount edited THEN the live selector still reports its fee`() = runTest {
        // Arrange
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
        runCurrent()
        val card = model.sendCard()
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns true
        val selectorRepository = model.createFeeSelectorRepository()
        val fee = mockk<FeeSelectorUM.Content>(relaxed = true) {
            every { selectedFeeItem } returns FeeItem.Market(fee = mockk(relaxed = true))
        }

        // Act
        card.amountField!!.onValueChange("10")
        selectorRepository.onResult(fee)
        runCurrent()

        // Assert
        assertThat(model.feeSelectorRepository.state.value).isSameInstanceAs(fee)
        model.onDestroy()
    }

    @Test
    fun `GIVEN all providers hidden and a loaded quote WHEN amount edited THEN the old quote is discarded`() =
        runTest {
            // Arrange
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()
            model.dataState = model.dataState.copy(
                amount = "5",
                selectedProvider = provider,
                selectedPairProviders = emptyList(),
                lastLoadedSwapStates = mapOf(provider to quotesLoadedState(provider)),
            )
            val card = model.sendCard()

            // Act
            card.amountField!!.onValueChange("10")
            runCurrent()

            // Assert
            assertThat(model.dataState.amount).isNull()
            assertThat(model.dataState.lastLoadedSwapStates).isEmpty()
            assertThat(model.uiState.swapButton.isEnabled).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN toggle off and a loaded quote WHEN amount edited THEN the old quote stays until the new one arrives`() =
        runTest {
            // Arrange
            every { swapFeatureToggles.isSwapFromAmountBeforeToEnabled } returns false
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            runCurrent()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()
            val oldQuote = quotesLoadedState(provider)
            model.dataState = model.dataState.copy(
                amount = "5",
                selectedProvider = provider,
                lastLoadedSwapStates = mapOf(provider to oldQuote),
            )
            val card = model.sendCard()

            // Act
            card.amountField!!.onValueChange("10")
            runCurrent()

            // Assert
            assertThat(model.dataState.amount).isEqualTo("5")
            assertThat(model.dataState.lastLoadedSwapStates).containsExactly(provider, oldQuote)
            model.onDestroy()
        }

    @Test
    fun `GIVEN below-minimum edit pending WHEN pair becomes unsupported THEN late validation keeps the amount reset`() =
        runTest {
            // Arrange
            val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
            advanceUntilIdle()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()
            val minimumLoaded = CompletableDeferred<Unit>()
            coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } coAnswers {
                minimumLoaded.await()
                Either.Right(BigDecimal.TEN)
            }
            coEvery { swapInteractor.findProvidersForPairWithCheck(any(), any(), any()) } returns emptyList()
            coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null

            // Act
            model.enterAmount("5")
            runCurrent()
            model.chooseToTokenBridge.onCurrencyChosen.trySend(chooseTokenResult(mockk(relaxed = true)))
            runCurrent()
            minimumLoaded.complete(Unit)
            runCurrent()

            // Assert
            assertThat(model.sendCard().amountField?.value).isNotEqualTo("5")
            model.onDestroy()
        }

    private companion object {
        const val DEBOUNCE_MS = 1_000L
        const val QUOTE_POLLING_MS = 10_000L
    }

    private fun SwapModel.sendCard(): SwapCardState.SwapCardData = uiState.sendCardData as SwapCardState.SwapCardData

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