package com.tangem.feature.swap.model

import arrow.core.Either
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Amount
import com.tangem.blockchain.common.transaction.Fee
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.feature.swap.createHotWallet
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.ResolvedFlow
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.domain.models.ui.SwapState
import com.tangem.feature.swap.models.states.ProviderState
import com.tangem.feature.swap.models.states.SwapNotificationUM
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeItem
import com.tangem.feature.swap.mcp.createToken
import com.tangem.features.send.api.subcomponents.feeSelector.entity.FeeSelectorUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

/**
 * [SwapModel] under the max fee coverage toggle: which amount is quoted, which one is swapped, and which provider is
 * picked when the selected one is gone.
 */
internal class SwapModelMaxFeeCoverageTest : SwapModelTestBase() {

    private val wallet = createHotWallet(walletId = userWalletId)
    private val fromStatus = createSwapCurrencyStatus(wallet = wallet)
    private val toStatus = createSwapCurrencyStatus(currency = createToken(), wallet = wallet)
    private val selectedProvider = swapProvider(id = "changelly", type = ExchangeProviderType.CEX)
    private val otherProvider = swapProvider(id = "changenow", type = ExchangeProviderType.CEX)

    @BeforeEach
    fun setUp() {
        clearMocks(swapInteractor, swapFeatureToggles, swapTransferInteractor)
        setUpBase()
        every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns true
        every { swapTransferInteractor.shouldTransferInsteadOfSwap(any(), any()) } returns false
        coEvery { initialCurrenciesResolver.invoke(any(), any(), any(), any(), any()) } returns (fromStatus to toStatus)
        coEvery { swapInteractor.getPair(any(), any(), any()) } returns Either.Left(ExpressError.UnknownError())
        coEvery { getFeePaidCryptoCurrencyStatusSyncUseCase(any(), any()) } returns Either.Right(null)
        coEvery { getMinimumTransactionAmountSyncUseCase(any(), any()) } returns Either.Right(null)
        // A quote request that never answers: the test only checks what was requested
        coEvery { swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            awaitCancellation()
        }
    }

    @Nested
    inner class FeeApplied {

        @Test
        fun `GIVEN entered amount quoted AND fee cuts it WHEN fee applied THEN the cut amount is quoted from the selected provider`() =
            runTest {
                // Arrange
                val model = createLoadedModel()
                stubAppliedFee(model, balanceStatus = feeAdjusted(CUT))

                // Act
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()

                // Assert
                assertThat(model.dataState.requestAmount).isEqualTo(CUT)
                verifyQuoteRequested(providers = listOf(selectedProvider), amount = CUT)
                model.onDestroy()
            }

        @Test
        fun `GIVEN re-quote of the cut amount in flight WHEN the fee selector emits again THEN the entered amount quote is not shown`() =
            runTest {
                // Arrange
                val model = createLoadedModel()
                coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } returns
                    quote(provider = selectedProvider, quotedAmount = ENTERED, balanceStatus = feeAdjusted(CUT))
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()
                val notificationsBefore = model.uiState.notifications

                // Act
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()

                // Assert
                assertThat(model.uiState.swapButton.isEnabled).isFalse()
                assertThat(model.uiState.notifications).isEqualTo(notificationsBefore)
                model.onDestroy()
            }

        @Test
        fun `GIVEN toggle off AND fee cuts the amount WHEN fee applied THEN nothing is re-quoted`() = runTest {
            // Arrange
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns false
            val model = createLoadedModel()
            stubAppliedFee(model, balanceStatus = feeAdjusted(CUT))

            // Act
            model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
            runCurrent()

            // Assert
            assertThat(model.dataState.requestAmount).isEqualTo(ENTERED)
            coVerify(exactly = 0) { swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any()) }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RequoteResult {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN amount cut by the fee WHEN the re-quote arrives THEN the fee reloads only for DEX`(
            model: RequoteFeeReloadModel,
        ) = runTest {
            // Arrange
            val provider = swapProvider(id = "provider", type = model.providerType)
            val swapModel = createLoadedModel(provider = provider)
            val requoted = quote(provider = provider, quotedAmount = CUT, balanceStatus = feeAdjusted(CUT))
            coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } returns
                quote(provider = provider, quotedAmount = ENTERED, balanceStatus = feeAdjusted(CUT)) andThen requoted
            coEvery {
                swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any())
            } returns mapOf(provider to requoted)
            clearMocks(feeSelectorReloadTrigger, answers = false)

            // Act
            swapModel.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
            runCurrent()

            // Assert
            verifyQuoteRequested(providers = listOf(provider), amount = CUT)
            coVerify(exactly = model.expectedFeeReloads) { feeSelectorReloadTrigger.triggerUpdate(any()) }
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            RequoteFeeReloadModel(
                name = "GIVEN CEX THEN no reload: its fee doesn't depend on the quote",
                providerType = ExchangeProviderType.CEX,
                expectedFeeReloads = 0,
            ),
            RequoteFeeReloadModel(
                name = "GIVEN DEX THEN reloaded for the new swap data",
                providerType = ExchangeProviderType.DEX,
                expectedFeeReloads = 1,
            ),
        )
    }

    data class RequoteFeeReloadModel(
        val name: String,
        val providerType: ExchangeProviderType,
        val expectedFeeReloads: Int,
    ) {
        override fun toString() = name
    }

    @Nested
    inner class FeeSheetClosed {

        @Test
        fun `GIVEN cut amount requested WHEN fee sheet closes with another fee THEN the entered amount is quoted again`() =
            runTest {
                // Arrange
                val model = createLoadedModel(requestedAmount = CUT)
                model.feeSelectorRepository.state.value = feeContent(fee = "0.01")
                model.feeSelectorRepository.choosingInProgress(true)
                model.feeSelectorRepository.state.value = feeContent(fee = "0.02")

                // Act
                model.feeSelectorRepository.choosingInProgress(false)
                runCurrent()

                // Assert
                assertThat(model.dataState.feeAdjustedRequest).isNull()
                verifyQuoteRequested(providers = listOf(selectedProvider, otherProvider), amount = ENTERED)
                model.onDestroy()
            }

        @Test
        fun `GIVEN cut amount requested WHEN fee sheet closes with the same fee THEN the cut amount stays requested`() =
            runTest {
                // Arrange
                val model = createLoadedModel(requestedAmount = CUT)
                model.feeSelectorRepository.state.value = feeContent(fee = "0.01")
                model.feeSelectorRepository.choosingInProgress(true)

                // Act
                model.feeSelectorRepository.choosingInProgress(false)
                runCurrent()

                // Assert
                assertThat(model.dataState.requestAmount).isEqualTo(CUT)
                coVerify(exactly = 0) {
                    swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any())
                }
                model.onDestroy()
            }
    }

    @Nested
    inner class SwapClicked {

        @Test
        fun `GIVEN cut amount requested WHEN swap clicked THEN the cut amount is swapped`() = runTest {
            // Arrange
            coEvery { swapInteractor.getUnfulfilledReceiveRequirement(any()) } returns null
            coEvery {
                swapInteractor.onSwap(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } coAnswers { awaitCancellation() }
            val model = createLoadedModel(requestedAmount = CUT)
            model.feeSelectorRepository.state.value = feeContent(fee = "0.01")

            // Act
            model.uiState.swapButton.onClick()
            runCurrent()

            // Assert
            coVerify(exactly = 1) {
                swapInteractor.onSwap(
                    fromSwapCurrencyStatus = any(),
                    toSwapCurrencyStatus = any(),
                    swapProvider = selectedProvider,
                    swapData = any(),
                    amountToSwap = CUT,
                    balanceStatus = any(),
                    fee = any(),
                    expressOperationType = any(),
                    isTangemPayWithdrawal = any(),
                    integratedApproval = any(),
                    customSlippage = any(),
                    quoteDefaultSlippages = any(),
                    intentId = any(),
                )
            }
            model.onDestroy()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ProviderFallback {

        private val tooSmallProvider = swapProvider(id = "changehero", type = ExchangeProviderType.CEX)
        private val quotedProvider = swapProvider(id = "simpleswap", type = ExchangeProviderType.CEX)

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN no selected provider AND first quote too small WHEN quotes arrive THEN fallback provider selected`(
            model: FallbackModel,
        ) = runTest {
            // Arrange
            every { swapFeatureToggles.isMaxFeeCoverageEnabled } returns model.isToggleOn
            coEvery {
                swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any())
            } returns mapOf(
                tooSmallProvider to SwapState.SwapError(
                    fromTokenInfo = createQuotesLoadedState(provider = tooSmallProvider, from = fromStatus).fromTokenInfo,
                    error = ExpressDataError.ExchangeTooSmallAmountError(code = 2250, amount = SwapAmount(BigDecimal.TEN, DECIMALS)),
                    balanceStatus = SwapBalanceStatus.Pending,
                ),
                quotedProvider to createQuotesLoadedState(provider = quotedProvider, from = fromStatus, to = toStatus),
            )
            val swapModel = createLoadedModel()
            swapModel.dataState = swapModel.dataState.copy(
                selectedProvider = null,
                selectedPairProviders = listOf(tooSmallProvider, quotedProvider),
                lastLoadedSwapStates = emptyMap(),
            )

            // Act
            swapModel.onStart()
            runCurrent()

            // Assert
            assertThat(swapModel.dataState.selectedProvider?.providerId).isEqualTo(model.expectedProviderId)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            FallbackModel(
                name = "GIVEN toggle on THEN the provider with a quote",
                isToggleOn = true,
                expectedProviderId = "simpleswap",
            ),
            FallbackModel(
                name = "GIVEN toggle off THEN the first provider as before",
                isToggleOn = false,
                expectedProviderId = "changehero",
            ),
        )
    }

    data class FallbackModel(val name: String, val isToggleOn: Boolean, val expectedProviderId: String) {
        override fun toString() = name
    }

    @Nested
    inner class RestrictedTick {

        @Test
        fun `GIVEN cut amount re-quoted AND selected provider fails WHEN first tick returns THEN the rest are quoted for the cut amount`() =
            runTest {
                // Arrange
                val model = createLoadedModel()
                val staleOtherQuote = quote(provider = otherProvider, quotedAmount = ENTERED)
                model.dataState = model.dataState.copy(
                    lastLoadedSwapStates = model.dataState.lastLoadedSwapStates + (otherProvider to staleOtherQuote),
                )
                coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } coAnswers { firstArg() }
                stubAppliedFee(model, balanceStatus = feeAdjusted(CUT))
                val freshOtherQuote = quote(provider = otherProvider, quotedAmount = CUT, balanceStatus = feeAdjusted(CUT))
                coEvery {
                    swapInteractor.findBestQuote(any(), any(), listOf(selectedProvider), any(), any(), any(), any(), any())
                } returns mapOf(selectedProvider to failedQuote(selectedProvider))
                coEvery {
                    swapInteractor.findBestQuote(any(), any(), listOf(otherProvider), any(), any(), any(), any(), any())
                } returns mapOf(otherProvider to freshOtherQuote)

                // Act
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()

                // Assert
                verifyQuoteRequested(providers = listOf(otherProvider), amount = CUT)
                assertThat(model.dataState.selectedProvider).isEqualTo(otherProvider)
                assertThat(model.dataState.getCurrentLoadedSwapState()).isEqualTo(freshOtherQuote)
                model.onDestroy()
            }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CutBelowMinimum {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN fee cuts the amount below the provider minimum WHEN the re-quote fails THEN min amount error names the fee AND fee coverage is shown`(
            model: CutBelowMinimumModel,
        ) = runTest {
            // Arrange
            val provider = swapProvider(id = "provider", type = model.providerType)
            val swapModel = createLoadedModel(provider = provider)
            coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } returns
                quote(provider = provider, quotedAmount = ENTERED, balanceStatus = feeAdjusted(CUT))
            coEvery {
                swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any())
            } returns mapOf(
                provider to SwapState.SwapError(
                    fromTokenInfo = quote(provider = provider, quotedAmount = CUT).fromTokenInfo,
                    error = ExpressDataError.ExchangeTooSmallAmountError(
                        code = 2250,
                        amount = SwapAmount(BigDecimal(model.minimum), DECIMALS),
                    ),
                    balanceStatus = SwapBalanceStatus.Pending,
                ),
            )

            // Act
            swapModel.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
            runCurrent()

            // Assert
            val notifications = swapModel.uiState.notifications
            val minimumErrors = notifications.filterIsInstance<SwapNotificationUM.Error.MinimalAmountError>()
            assertThat(minimumErrors.map { it.isMissedByFee }).containsExactly(model.isMissedByFee)
            assertThat(notifications.filterIsInstance<NotificationUM.Warning.FeeCoverageNotification>()).hasSize(1)
            swapModel.onDestroy()
        }

        private fun provideTestModels() = listOf(
            CutBelowMinimumModel(
                name = "GIVEN CEX AND entered amount meets the minimum",
                providerType = ExchangeProviderType.CEX,
                minimum = "0.99",
                isMissedByFee = true,
            ),
            CutBelowMinimumModel(
                name = "GIVEN DEX AND entered amount meets the minimum",
                providerType = ExchangeProviderType.DEX,
                minimum = "0.99",
                isMissedByFee = true,
            ),
            CutBelowMinimumModel(
                name = "GIVEN CEX AND entered amount below the minimum too",
                providerType = ExchangeProviderType.CEX,
                minimum = "1.5",
                isMissedByFee = false,
            ),
        )
    }

    data class CutBelowMinimumModel(
        val name: String,
        val providerType: ExchangeProviderType,
        val minimum: String,
        val isMissedByFee: Boolean,
    ) {
        override fun toString() = name
    }

    @Nested
    inner class ProviderSelected {

        @Test
        fun `GIVEN cut amount requested WHEN another provider selected THEN the entered amount is quoted AND the fee reloads after it`() =
            runTest {
                // Arrange
                val model = createLoadedModel(requestedAmount = CUT)
                model.dataState = model.dataState.copy(
                    lastLoadedSwapStates = model.dataState.lastLoadedSwapStates +
                        (otherProvider to quote(provider = otherProvider, quotedAmount = CUT)),
                )
                model.feeSelectorRepository.state.value = feeContent(fee = "0.01")
                coEvery {
                    swapInteractor.findBestQuote(any(), any(), any(), any(), any(), any(), any(), any())
                } returns mapOf(
                    selectedProvider to quote(provider = selectedProvider, quotedAmount = ENTERED),
                    otherProvider to quote(provider = otherProvider, quotedAmount = ENTERED),
                )
                clearMocks(feeSelectorReloadTrigger, answers = false)

                // Act
                model.actions.onProviderSelect(otherProvider.providerId)
                runCurrent()

                // Assert
                verifyQuoteRequested(providers = listOf(selectedProvider, otherProvider), amount = ENTERED)
                coVerify(exactly = 1) { feeSelectorReloadTrigger.triggerUpdate(any()) }
                model.onDestroy()
            }
    }

    @Nested
    inner class AmountChanged {

        @Test
        fun `GIVEN cut amount requested WHEN amount changed and changed back THEN the entered amount is quoted`() =
            runTest {
                // Arrange
                val model = createLoadedModel(requestedAmount = CUT)

                // Act
                model.actions.onAmountChanged("0.5")
                advanceTimeBy(DEBOUNCE_MS + 1)
                runCurrent()
                model.actions.onAmountChanged(ENTERED)
                advanceTimeBy(DEBOUNCE_MS + 1)
                runCurrent()

                // Assert
                assertThat(model.dataState.feeAdjustedRequest).isNull()
                verifyQuoteRequested(providers = listOf(selectedProvider, otherProvider), amount = ENTERED)
                model.onDestroy()
            }
    }

    @Nested
    inner class ProviderSheetOpen {

        @Test
        fun `GIVEN provider sheet open WHEN the re-quote makes another provider best THEN best rate badge moves to it and it is first`() =
            runTest {
                // Arrange
                val model = createLoadedModel()
                model.dataState = model.dataState.copy(
                    lastLoadedSwapStates = mapOf(
                        selectedProvider to quote(provider = selectedProvider, quotedAmount = ENTERED, toFiat = "120"),
                        otherProvider to quote(provider = otherProvider, quotedAmount = ENTERED, toFiat = "110"),
                    ),
                )
                SlotTracker(model.flatSheetSlotNavigation)
                model.actions.onProviderClick(selectedProvider.providerId)
                coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } coAnswers { firstArg() }
                stubAppliedFee(model, balanceStatus = feeAdjusted(CUT))
                val requotedSelected = quote(
                    provider = selectedProvider,
                    quotedAmount = CUT,
                    balanceStatus = feeAdjusted(CUT),
                    toFiat = "100",
                )
                coEvery {
                    swapInteractor.findBestQuote(any(), any(), listOf(selectedProvider), any(), any(), any(), any(), any())
                } returns mapOf(selectedProvider to requotedSelected)

                // Act
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()

                // Assert
                val rows = model.providersSheetSource.value.allProviders.map { row ->
                    row.id to (row as ProviderState.Content).additionalBadge
                }
                assertThat(rows).containsExactly(
                    otherProvider.providerId to ProviderState.AdditionalBadge.BestTrade,
                    selectedProvider.providerId to ProviderState.AdditionalBadge.Empty,
                ).inOrder()
                model.onDestroy()
            }

        @Test
        fun `GIVEN provider sheet open AND only the selected provider re-quoted for the cut amount WHEN it still has the best rate THEN it keeps the badge and stays first`() =
            runTest {
                // Arrange
                val model = createLoadedModel()
                model.dataState = model.dataState.copy(
                    lastLoadedSwapStates = mapOf(
                        selectedProvider to quote(provider = selectedProvider, quotedAmount = ENTERED, toFiat = "120"),
                        otherProvider to quote(provider = otherProvider, quotedAmount = ENTERED, toFiat = "119"),
                    ),
                )
                SlotTracker(model.flatSheetSlotNavigation)
                model.actions.onProviderClick(selectedProvider.providerId)
                coEvery { swapInteractor.applySwapFee(any(), any(), any(), any()) } coAnswers { firstArg() }
                stubAppliedFee(model, balanceStatus = feeAdjusted(CUT))
                val requotedSelected = quote(
                    provider = selectedProvider,
                    quotedAmount = CUT,
                    balanceStatus = feeAdjusted(CUT),
                    toFiat = "118.56",
                )
                coEvery {
                    swapInteractor.findBestQuote(any(), any(), listOf(selectedProvider), any(), any(), any(), any(), any())
                } returns mapOf(selectedProvider to requotedSelected)

                // Act
                model.feeSelectorRepository.onResult(feeContent(fee = "0.01"))
                runCurrent()

                // Assert
                val rows = model.providersSheetSource.value.allProviders.map { row ->
                    row.id to (row as ProviderState.Content).additionalBadge
                }
                assertThat(rows).containsExactly(
                    selectedProvider.providerId to ProviderState.AdditionalBadge.BestTrade,
                    otherProvider.providerId to ProviderState.AdditionalBadge.Empty,
                ).inOrder()
                model.onDestroy()
            }
    }

    private fun TestScope.createLoadedModel(
        requestedAmount: String? = null,
        provider: SwapProvider = selectedProvider,
    ): SwapModel {
        val model = createModel(dispatchers = createTestingCoroutineDispatcherProvider())
        runCurrent()
        model.dataState = model.dataState.copy(
            fromSwapCurrencyStatus = fromStatus,
            toSwapCurrencyStatus = toStatus,
            amount = ENTERED,
            selectedProvider = provider,
            selectedPairProviders = listOf(provider, otherProvider),
            lastLoadedSwapStates = mapOf(
                provider to quote(provider = provider, quotedAmount = requestedAmount ?: ENTERED),
            ),
            feeAdjustedRequest = requestedAmount?.let { amount ->
                FeeAdjustedRequest(
                    quoteKey = SlippageQuoteKey(fromStatus, toStatus, ENTERED),
                    amount = amount,
                    quoteFlow = ResolvedFlow.CexLike,
                )
            },
        )
        clearMocks(swapInteractor, answers = false)
        return model
    }

    private fun stubAppliedFee(model: SwapModel, balanceStatus: SwapBalanceStatus) {
        val loadedQuote = model.dataState.lastLoadedSwapStates.getValue(selectedProvider) as SwapState.QuotesLoadedState
        val patchedQuote = quote(provider = selectedProvider, quotedAmount = ENTERED, balanceStatus = balanceStatus)
        coEvery { swapInteractor.applySwapFee(loadedQuote, any(), any(), any()) } returns patchedQuote
    }

    private fun quote(
        provider: SwapProvider,
        quotedAmount: String,
        balanceStatus: SwapBalanceStatus = SwapBalanceStatus.Sufficient,
        toFiat: String? = null,
    ): SwapState.QuotesLoadedState {
        val state = createQuotesLoadedState(
            provider = provider,
            fromAmount = quotedAmount,
            from = fromStatus,
            to = toStatus,
            balanceStatus = balanceStatus,
        )
        if (toFiat == null) return state
        return state.copy(
            fromTokenInfo = state.fromTokenInfo.copy(amountFiat = BigDecimal(quotedAmount).multiply(BigDecimal("100"))),
            toTokenInfo = state.toTokenInfo.copy(
                tokenAmount = state.toTokenInfo.tokenAmount.copy(value = BigDecimal(toFiat).setScale(DECIMALS)),
                amountFiat = BigDecimal(toFiat),
            ),
        )
    }

    private fun failedQuote(provider: SwapProvider) = SwapState.SwapError(
        fromTokenInfo = quote(provider = provider, quotedAmount = CUT).fromTokenInfo,
        error = ExpressDataError.UnknownError(),
        balanceStatus = SwapBalanceStatus.Pending,
    )

    private fun feeContent(fee: String): FeeSelectorUM.Content {
        val networkFee = Fee.Common(Amount(currencySymbol = "ETH", value = BigDecimal(fee), decimals = DECIMALS))
        return mockk(relaxed = true) { every { selectedFeeItem } returns FeeItem.Market(fee = networkFee) }
    }

    private fun feeAdjusted(amount: String) =
        SwapBalanceStatus.FeeAdjustedAmount(adjustedAmount = SwapAmount(BigDecimal(amount), DECIMALS))

    private fun verifyQuoteRequested(providers: List<SwapProvider>, amount: String) = coVerify(exactly = 1) {
        swapInteractor.findBestQuote(
            fromSwapCurrencyStatus = any<SwapCurrencyStatus>(),
            toSwapCurrencyStatus = any(),
            providers = providers,
            amountToSwap = amount,
            reduceBalanceBy = any(),
            customSlippage = any(),
            quoteDefaultSlippages = any(),
            intentId = any(),
        )
    }

    private companion object {
        const val ENTERED = "1.0"
        const val CUT = "0.988"
        const val DECIMALS = 18
        const val DEBOUNCE_MS = 1_000L
    }
}