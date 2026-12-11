package com.tangem.features.foryou.impl.tokensummary.model

import android.text.format.DateFormat
import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.common.ui.markets.tokenselector.TokenSelectorEntry
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.message.DialogMessage
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.*
import com.tangem.domain.markets.CoinIndicators.Reading.Timeframe
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.model.ScenarioUnavailabilityReason
import com.tangem.features.commonfeatures.api.addtoportfolio.AddToPortfolioManager
import com.tangem.features.foryou.TokenOutlookVariantSupplier
import com.tangem.features.foryou.TokenSummaryComponent
import com.tangem.features.foryou.impl.analytics.ForYouAnalyticsEvent
import com.tangem.features.foryou.impl.toggles.ForYouFeatureToggles
import com.tangem.features.foryou.impl.tokensummary.entity.*
import com.tangem.features.foryou.impl.tokensummary.model.converter.TokenSentimentConverter
import com.tangem.features.foryou.model.ForYouPeriod
import com.tangem.features.swap.SwapFeatureEntry
import com.tangem.test.mock.MockAccounts
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

/**
 * Covers the model's analytics contract: which events each interaction reports and with which params.
 * The rest of the model's behaviour is asserted in [SwapHoldingsDelegateTest] and the converter tests.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TokenSummaryModelTest {

    private val currencyFactory = MockCryptoCurrencyFactory()
    private val ethereum = currencyFactory.createCoin(Blockchain.Ethereum)
    private val ethereumSymbol = ethereum.symbol
    private val ethereumNetwork = ethereum.network.name

    private val router: Router = mockk(relaxUnitFun = true)
    private val messageSender: UiMessageSender = mockk(relaxUnitFun = true)
    private val fetchCoinIndicatorsUseCase: FetchCoinIndicatorsUseCase = mockk()
    private val getCoinIndicatorsUpdatesUseCase: GetCoinIndicatorsUpdatesUseCase = mockk()
    private val indicatorsFlow = MutableStateFlow<Map<String, CoinIndicators>>(emptyMap())
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val forYouFeatureToggles: ForYouFeatureToggles = mockk {
        every { isTokenOutlookStatesEnabled } returns false
        every { isTokenSummaryButtonEnabled } returns false
        every { isSwapTokenFilterEnabled } returns false
    }

    // Real, never-written channels: the model only collects them, so nothing has to be emitted.
    private val addToPortfolioManager: AddToPortfolioManager = mockk(relaxed = true) {
        every { onDismiss } returns Channel()
        every { onSuccessAdded } returns Channel()
        every { onAddedTokenClick } returns Channel()
    }
    private val addToPortfolioManagerFactory: AddToPortfolioManager.Factory = mockk {
        every { create(any(), any(), any()) } returns addToPortfolioManager
    }

    private val swapHoldingsState = MutableStateFlow<SwapHoldingsState>(SwapHoldingsState.Loading)
    private val swapHoldingsDelegateFactory: SwapHoldingsDelegate.Factory = mockk {
        every { create(any(), any(), any()) } returns mockk { every { state } returns swapHoldingsState }
    }

    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val getTokenFullQuotesUseCase: GetTokenFullQuotesUseCase = mockk()
    private val tokenOutlookVariantSupplier: TokenOutlookVariantSupplier = mockk()

    private val marketDataClicks = mutableListOf<CryptoCurrency>()
    private var dismissCount = 0

    private var model: TokenSummaryModel? = null

    @BeforeEach
    fun setup() {
        clearMocks(analyticsEventHandler, router, messageSender, answers = false)
        marketDataClicks.clear()
        dismissCount = 0
        every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns false
        swapHoldingsState.value = SwapHoldingsState.Loading
        every { forYouFeatureToggles.isTokenOutlookStatesEnabled } returns false
        every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns false
        coEvery { fetchCoinIndicatorsUseCase(any(), any()) } returns Unit.right()
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } returns "MMM d"
        indicatorsFlow.value = emptyMap()
        every { getCoinIndicatorsUpdatesUseCase() } returns indicatorsFlow
        every { tokenOutlookVariantSupplier.isVariantB() } returns false
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns AppCurrency.Default.right()
        coEvery { getTokenFullQuotesUseCase(any(), any(), any(), any()) } returns QUOTES.right()
    }

    @AfterEach
    fun tearDown() {
        model?.onDestroy()
        model = null
        unmockkStatic(DateFormat::class)
    }

    @Nested
    inner class SummaryOpened {

        @Test
        fun `GIVEN portfolio token WHEN model created THEN token summary event reports token and blockchain`() =
            runTest {
                // Act
                createModel(testScope = this, token = portfolioToken(ethereum))

                // Assert
                assertThat(capturedEvent().params).containsExactly(
                    AnalyticsParam.TOKEN_PARAM, ethereum.symbol,
                    AnalyticsParam.BLOCKCHAIN, ethereum.network.name,
                )
            }

        @Test
        fun `GIVEN market token WHEN model created THEN token summary event reports token without blockchain`() =
            runTest {
                // Act
                createModel(testScope = this, token = marketToken(ethereum))

                // Assert — a market token has no single network, so the param is absent rather than guessed
                assertThat(capturedEvent().params).containsExactly(AnalyticsParam.TOKEN_PARAM, ethereum.symbol)
            }

        private fun capturedEvent(): AnalyticsEvent {
            val events = mutableListOf<AnalyticsEvent>()
            verify { analyticsEventHandler.send(capture(events)) }
            return events.single { it is ForYouAnalyticsEvent.TokenSummary }
        }
    }

    @Nested
    inner class TokenSummaryButton {

        @Test
        fun `GIVEN button toggle off WHEN model created THEN no button`() = runTest {
            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tokenSummaryButton).isNull()
        }

        @Test
        fun `GIVEN button toggle on and variant A WHEN model created THEN button shown, no price block`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true

                // Act
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.tokenSummaryButton).isNotNull()
                assertThat(model.uiState.value.priceBlock).isNull()
                coVerify(exactly = 0) { getTokenFullQuotesUseCase(any(), any(), any(), any()) }
            }

        @Test
        fun `GIVEN button toggle on and variant B WHEN model created THEN button shown`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            every { tokenOutlookVariantSupplier.isVariantB() } returns true

            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tokenSummaryButton).isNotNull()
        }

        @Test
        fun `GIVEN variant B and button toggle off WHEN model created THEN price block without button`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true

            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.priceBlock).isNotNull()
            assertThat(model.uiState.value.tokenSummaryButton).isNull()
        }

        @Test
        fun `GIVEN both off WHEN model created and period changed THEN nothing extra is requested or sent`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Act
                model.uiState.value.periodItems()[1].onClick()
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.priceBlock).isNull()
                assertThat(model.uiState.value.tokenSummaryButton).isNull()
                coVerify(exactly = 0) { getTokenFullQuotesUseCase(any(), any(), any(), any()) }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.PriceBlockShown>()) }
                verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.GoToTokenPage>()) }
            }

        @Test
        fun `GIVEN button toggle on and custom token WHEN model created THEN no button`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val customToken = mockk<CryptoCurrency>(relaxed = true) {
                every { id.rawCurrencyId } returns null
            }

            // Act
            val model = createModel(testScope = this, token = portfolioToken(customToken))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tokenSummaryButton).isNull()
        }

        @Test
        fun `GIVEN portfolio token WHEN button clicked THEN market data requested and event sent once`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            model.uiState.value.tokenSummaryButton!!.onClick()

            // Assert
            assertThat(marketDataClicks).containsExactly(ethereum)
            assertThat(dismissCount).isEqualTo(0)
            val expected = ForYouAnalyticsEvent.GoToTokenPage(token = ethereumSymbol, blockchain = ethereumNetwork)
            verify(exactly = 1) { analyticsEventHandler.send(expected) }
        }

        @Test
        fun `GIVEN summary opened from market data WHEN button clicked THEN it goes back instead of a new page`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true
                val model = createModel(testScope = this, token = marketToken(ethereum))
                advanceUntilIdle()

                // Act
                model.uiState.value.tokenSummaryButton!!.onClick()

                // Assert
                assertThat(dismissCount).isEqualTo(1)
                assertThat(marketDataClicks).isEmpty()
                verify(exactly = 1) {
                    analyticsEventHandler.send(ForYouAnalyticsEvent.GoToTokenPage(ethereumSymbol, null))
                }
            }

        @Test
        fun `GIVEN button shown WHEN model created THEN go to token page event is not sent`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenSummaryButtonEnabled } returns true

            // Act
            createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.GoToTokenPage>()) }
        }
    }

    @Nested
    inner class VariantB {

        @Test
        fun `GIVEN variant A WHEN model created THEN no price block`() = runTest {
            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.priceBlock).isNull()
            assertThat(model.uiState.value.isCardLayout).isFalse()
            coVerify(exactly = 0) { getTokenFullQuotesUseCase(any(), any(), any(), any()) }
        }

        @Test
        fun `GIVEN variant B WHEN quotes loaded THEN price block shows the Day change`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true

            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            val change = model.uiState.value.priceBlock?.change
            assertThat(change?.type).isEqualTo(PriceChangeType.UP)
        }

        @Test
        fun `GIVEN variant B WHEN price block shown and period changed THEN shown event is sent once`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            model.uiState.value.periodItems()[1].onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    ForYouAnalyticsEvent.PriceBlockShown(token = ethereumSymbol, blockchain = ethereumNetwork),
                )
            }
        }

        @Test
        fun `GIVEN variant B WHEN quotes requested THEN missing changes are kept null`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true

            // Act
            createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) { getTokenFullQuotesUseCase(any(), any(), any(), keepMissingChanges = true) }
        }

        @Test
        fun `GIVEN variant B and ETH on an L2 network WHEN quotes requested THEN Ethereum quotes are requested`() =
            runTest {
                // Arrange
                every { tokenOutlookVariantSupplier.isVariantB() } returns true
                val arbitrumEth = currencyFactory.createCoin(Blockchain.Arbitrum)

                // Act
                createModel(testScope = this, token = portfolioToken(arbitrumEth))
                advanceUntilIdle()

                // Assert
                coVerify(exactly = 1) {
                    getTokenFullQuotesUseCase(any(), CryptoCurrency.RawID("ethereum"), any(), any())
                }
            }

        @Test
        fun `GIVEN variant A WHEN period changed THEN nothing is requested and no new event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            model.uiState.value.periodItems()[1].onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.priceBlock).isNull()
            coVerify(exactly = 0) { getTokenFullQuotesUseCase(any(), any(), any(), any()) }
            verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.PriceBlockShown>()) }
        }

        @Test
        fun `GIVEN variant B and empty readings WHEN valid readings arrive THEN tabs stay with the selected period`() =
            runTest {
                // Arrange
                every { tokenOutlookVariantSupplier.isVariantB() } returns true
                indicatorsFlow.value = mapOf(ethereumSymbol.uppercase() to CoinIndicators(ethereumSymbol, emptyList()))
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()
                model.uiState.value.periodItems()[1].onClick()
                advanceUntilIdle()

                // Act
                indicatorsFlow.value = mapOf(
                    ethereumSymbol.uppercase() to CoinIndicators(
                        ethereumSymbol,
                        listOf(
                            CoinIndicators.Reading(
                                type = CoinIndicators.Reading.Type.RSI,
                                name = "RSI",
                                timeframe = Timeframe.WEEK,
                                value = BigDecimal("55"),
                                signal = CoinIndicators.Reading.Signal.NEUTRAL,
                                updatedAt = null,
                            ),
                        ),
                    ),
                )
                advanceUntilIdle()

                // Assert
                val items = model.uiState.value.periodItems()
                assertThat(items).hasSize(3)
                assertThat(items.single { it.isSelected }.id).isEqualTo(ForYouPeriod.Week.id)
                assertThat(model.uiState.value.priceBlock).isNotNull()
            }

        @Test
        fun `GIVEN variant A and empty readings WHEN model created THEN picker is Empty as before`() = runTest {
            // Arrange
            indicatorsFlow.value = mapOf(ethereumSymbol.uppercase() to CoinIndicators(ethereumSymbol, emptyList()))

            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.periodPicker).isEqualTo(PeriodPickerUM.Empty)
        }

        @Test
        fun `GIVEN variant B WHEN periods switched THEN the experiment is read once per screen`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            model.uiState.value.periodItems()[1].onClick()
            model.uiState.value.periodItems()[2].onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) { tokenOutlookVariantSupplier.isVariantB() }
        }

        @Test
        fun `GIVEN variant B and Day shown WHEN Week clicked THEN price block shows the Week change`() = runTest {
            // Arrange
            every { tokenOutlookVariantSupplier.isVariantB() } returns true
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            model.uiState.value.periodItems()[1].onClick()
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.priceBlock?.change?.type).isEqualTo(PriceChangeType.DOWN)
        }

        @Test
        fun `GIVEN variant B and no Month change WHEN Month clicked THEN price block stays without a change`() =
            runTest {
                // Arrange
                every { tokenOutlookVariantSupplier.isVariantB() } returns true
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Act
                model.uiState.value.periodItems()[2].onClick()
                advanceUntilIdle()

                // Assert
                val priceBlock = model.uiState.value.priceBlock
                assertThat(priceBlock).isNotNull()
                assertThat(priceBlock?.change).isNull()
            }

        @Test
        fun `GIVEN variant B and quotes unavailable WHEN model created THEN no price block and no shown event`() =
            runTest {
                // Arrange
                every { tokenOutlookVariantSupplier.isVariantB() } returns true
                coEvery { getTokenFullQuotesUseCase(any(), any(), any(), any()) } returns Unit.left()

                // Act
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.priceBlock).isNull()
                assertThat(model.uiState.value.isCardLayout).isTrue()
                verify(exactly = 0) { analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.PriceBlockShown>()) }
            }
    }

    @Nested
    inner class PeriodClick {

        @Test
        fun `GIVEN Day selected WHEN Week clicked THEN token summary interval event carries Week`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            val state = model.uiState.value

            // Act
            state.periodItems()[1].onClick()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(
                    ForYouAnalyticsEvent.TokenSummaryInterval(
                        token = ethereumSymbol,
                        blockchain = ethereumNetwork,
                        period = "Week",
                    ),
                )
            }
        }

        @Test
        fun `GIVEN Day selected WHEN Week clicked THEN Week segment becomes selected`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum), selectedPeriodId = "0")

            // Act
            model.uiState.value.periodItems()[1].onClick()

            // Assert
            val selectedIds = model.uiState.value.periodItems().filter { it.isSelected }.map { it.id }
            assertThat(selectedIds).containsExactly(ForYouPeriod.Week.id)
        }

        @Test
        fun `GIVEN Day selected WHEN Day clicked again THEN no interval event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum), selectedPeriodId = "0")
            val state = model.uiState.value

            // Act
            state.periodItems()[0].onClick()

            // Assert
            verify(exactly = 0) {
                analyticsEventHandler.send(ofType<ForYouAnalyticsEvent.TokenSummaryInterval>())
            }
        }
    }

    @Nested
    inner class BottomButton {

        @Test
        fun `GIVEN a swappable holding WHEN bottom button clicked THEN go to swap event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            swapHoldingsState.value = SwapHoldingsState.Resolved(holdings = listOf(holding()))
            advanceUntilIdle()

            // Act
            model.clickBottomButton()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(ForYouAnalyticsEvent.GoToSwap(token = ethereumSymbol, blockchain = ethereumNetwork))
            }
        }

        @Test
        fun `GIVEN a swappable holding WHEN bottom button clicked THEN swap route carries the For You source`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                swapHoldingsState.value = SwapHoldingsState.Resolved(holdings = listOf(holding()))
                advanceUntilIdle()

                // Act
                model.clickBottomButton()

                // Assert
                val expected = SwapFeatureEntry(
                    userWalletId = WALLET_ID,
                    fromCryptoCurrency = ethereum,
                    screenSource = AnalyticsParam.ScreensSources.ForYou.value,
                )
                verify { router.push(route = expected, onComplete = any()) }
            }

        @Test
        fun `GIVEN a held token with zero balance WHEN bottom button clicked THEN add funds event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            swapHoldingsState.value = SwapHoldingsState.ZeroBalance
            advanceUntilIdle()

            // Act
            model.clickBottomButton()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(ForYouAnalyticsEvent.AddFunds(token = ethereumSymbol, blockchain = ethereumNetwork))
            }
        }

        @Test
        fun `GIVEN an unheld token WHEN bottom button clicked THEN the same add funds event is sent`() = runTest {
            // Arrange — the button reads "Add funds" here too, so it reports the same event
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            swapHoldingsState.value = SwapHoldingsState.NotHeld
            advanceUntilIdle()

            // Act
            model.clickBottomButton()

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(ForYouAnalyticsEvent.AddFunds(token = ethereumSymbol, blockchain = ethereumNetwork))
            }
        }
    }

    @Nested
    inner class IndicatorInfo {

        @Test
        fun `GIVEN galaxy score indicator WHEN info clicked THEN indicator info event reports Galaxy Score`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, token = portfolioToken(ethereum))

                // Act
                model.uiState.value.onInfoClick(indicatorRow(IndicatorType.GalaxyScore, title = "Galaxy score"))

                // Assert — not the display title, which is "Galaxy score"
                val events = mutableListOf<AnalyticsEvent>()
                verify { analyticsEventHandler.send(capture(events)) }
                val event = events.single { it is ForYouAnalyticsEvent.IndicatorInfo }
                assertThat(event.params).containsExactly("Info", "Galaxy Score")
            }

        @Test
        fun `GIVEN MA cross indicator WHEN info clicked THEN indicator info event is sent`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))

            // Act
            model.uiState.value.onInfoClick(indicatorRow(IndicatorType.MA_CROSS))

            // Assert
            verify(exactly = 1) {
                analyticsEventHandler.send(ForYouAnalyticsEvent.IndicatorInfo(info = "MA Cross"))
            }
        }
    }

    @Nested
    inner class IndicatorsRequest {

        private val cantLoadData = TokenSentimentConverter(timeframe = Timeframe.DAY, isOutlookStatesEnabled = true)
            .convertNoResponse()

        @Test
        fun `GIVEN states enabled and cold cache WHEN request is pending THEN sentiment is Loading`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenOutlookStatesEnabled } returns true
            val response = CompletableDeferred<Either<Throwable, Unit>>()
            coEvery { fetchCoinIndicatorsUseCase(any(), any()) } coAnswers { response.await() }

            // Act
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tokenSentiment).isEqualTo(TokenSentimentUM.Loading)
            response.complete(Unit.right())
        }

        @Test
        fun `GIVEN states enabled and cold cache WHEN request succeeds without the symbol THEN cant load data`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isTokenOutlookStatesEnabled } returns true
                val response = CompletableDeferred<Either<Throwable, Unit>>()
                coEvery { fetchCoinIndicatorsUseCase(any(), any()) } coAnswers { response.await() }
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Act
                response.complete(Unit.right())
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.tokenSentiment).isEqualTo(cantLoadData)
            }

        @Test
        fun `GIVEN states enabled and cold cache WHEN request fails THEN cant load data`() = runTest {
            // Arrange
            every { forYouFeatureToggles.isTokenOutlookStatesEnabled } returns true
            val response = CompletableDeferred<Either<Throwable, Unit>>()
            coEvery { fetchCoinIndicatorsUseCase(any(), any()) } coAnswers { response.await() }
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            advanceUntilIdle()

            // Act
            response.complete(IllegalStateException("no network").left())
            advanceUntilIdle()

            // Assert
            assertThat(model.uiState.value.tokenSentiment).isEqualTo(cantLoadData)
        }

        @Test
        fun `GIVEN states disabled and cold cache WHEN request is pending THEN sentiment is NoResponse as before`() =
            runTest {
                // Arrange
                val response = CompletableDeferred<Either<Throwable, Unit>>()
                coEvery { fetchCoinIndicatorsUseCase(any(), any()) } coAnswers { response.await() }

                // Act
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                advanceUntilIdle()

                // Assert
                assertThat(model.uiState.value.tokenSentiment).isEqualTo(TokenSentimentUM.Empty.NoResponse)
                response.complete(Unit.right())
            }
    }

    @Nested
    inner class SwapTokenFilter {

        private val unavailableReason = ScenarioUnavailabilityReason.TokenNoQuotes(cryptoCurrencyName = "Ethereum")
        private val selectedAccountIds = setOf(
            MockAccounts.createAccount(derivationIndex = 1, userWalletId = OTHER_WALLET_ID).accountId,
        )

        @Test
        fun `GIVEN filter toggle on WHEN model created THEN holdings are narrowed down to the selected accounts`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns true

                // Act
                createModel(
                    testScope = this,
                    token = portfolioToken(ethereum),
                    selectedAccountIds = selectedAccountIds,
                )

                // Assert
                verify(exactly = 1) {
                    swapHoldingsDelegateFactory.create(any(), portfolioToken(ethereum), selectedAccountIds)
                }
            }

        @Test
        fun `GIVEN filter toggle off WHEN model created THEN holdings are not narrowed down to any account`() =
            runTest {
                // Act
                createModel(
                    testScope = this,
                    token = portfolioToken(ethereum),
                    selectedAccountIds = selectedAccountIds,
                )

                // Assert
                verify(exactly = 1) { swapHoldingsDelegateFactory.create(any(), portfolioToken(ethereum), null) }
            }

        @Test
        fun `GIVEN filter toggle on and only one holding available WHEN go to swap clicked THEN swap opens from it`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns true
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                swapHoldingsState.value = SwapHoldingsState.Resolved(
                    holdings = listOf(holding(WALLET_ID, unavailableReason), holding(OTHER_WALLET_ID)),
                )
                advanceUntilIdle()

                // Act
                model.clickBottomButton()

                // Assert
                val expected = SwapFeatureEntry(
                    userWalletId = OTHER_WALLET_ID,
                    fromCryptoCurrency = ethereum,
                    screenSource = AnalyticsParam.ScreensSources.ForYou.value,
                )
                verify(exactly = 1) { router.push(route = expected, onComplete = any()) }
            }

        @Test
        fun `GIVEN filter toggle off and only one holding available WHEN go to swap clicked THEN chooser opens`() =
            runTest {
                // Arrange
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                val activated = mutableListOf<TokenSummaryBottomSheetConfig?>()
                model.bottomSheetNavigation.subscribe { event -> activated += event.transformer(null) }
                val holdings = listOf(holding(WALLET_ID, unavailableReason), holding(OTHER_WALLET_ID))
                swapHoldingsState.value = SwapHoldingsState.Resolved(holdings = holdings)
                advanceUntilIdle()

                // Act
                model.clickBottomButton()

                // Assert
                assertThat(activated).containsExactly(TokenSummaryBottomSheetConfig.SwapChooser)
                assertThat(model.swapHoldings.value).isEqualTo(holdings)
                verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            }

        @Test
        fun `GIVEN filter toggle on and several holdings available WHEN go to swap clicked THEN chooser lists only them`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns true
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                val activated = mutableListOf<TokenSummaryBottomSheetConfig?>()
                model.bottomSheetNavigation.subscribe { event -> activated += event.transformer(null) }
                val available = listOf(holding(WALLET_ID), holding(OTHER_WALLET_ID))
                swapHoldingsState.value = SwapHoldingsState.Resolved(
                    holdings = available + holding(WALLET_ID, unavailableReason),
                )
                advanceUntilIdle()

                // Act
                model.clickBottomButton()

                // Assert
                assertThat(activated).containsExactly(TokenSummaryBottomSheetConfig.SwapChooser)
                assertThat(model.swapHoldings.value).isEqualTo(available)
                verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            }

        @Test
        fun `GIVEN filter toggle on and no holding available WHEN go to swap clicked THEN unavailability is explained`() =
            runTest {
                // Arrange
                every { forYouFeatureToggles.isSwapTokenFilterEnabled } returns true
                val model = createModel(testScope = this, token = portfolioToken(ethereum))
                val activated = mutableListOf<TokenSummaryBottomSheetConfig?>()
                model.bottomSheetNavigation.subscribe { event -> activated += event.transformer(null) }
                swapHoldingsState.value = SwapHoldingsState.Resolved(
                    holdings = listOf(holding(WALLET_ID, unavailableReason), holding(OTHER_WALLET_ID, unavailableReason)),
                )
                advanceUntilIdle()

                // Act
                model.clickBottomButton()

                // Assert
                verify(exactly = 1) { messageSender.send(any<DialogMessage>()) }
                assertThat(activated).isEmpty()
                verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            }
    }

    @Nested
    inner class OutlookInfo {

        @Test
        fun `GIVEN token summary WHEN outlook info clicked THEN outlook info sheet is opened`() = runTest {
            // Arrange
            val model = createModel(testScope = this, token = portfolioToken(ethereum))
            val activated = mutableListOf<TokenSummaryBottomSheetConfig?>()
            model.bottomSheetNavigation.subscribe { event -> activated += event.transformer(null) }

            // Act
            model.uiState.value.onOutlookInfoClick()

            // Assert
            assertThat(activated).containsExactly(TokenSummaryBottomSheetConfig.OutlookInfo)
        }
    }

    /** The clicked row: analytics reports its [IndicatorType], not the backend name shown as [title] */
    private fun indicatorRow(indicatorType: IndicatorType, title: String = "name from backend") =
        TokenIndicatorUM.NoData(indicatorType = indicatorType, title = title)

    private fun TokenSummaryUm.periodItems(): List<TangemSegmentedControl.Item> =
        (periodPicker as PeriodPickerUM.Content).items

    private fun TokenSummaryModel.clickBottomButton() {
        (uiState.value.bottomButton as BottomButtonUM.Content).onClick()
    }

    private fun portfolioToken(currency: CryptoCurrency) =
        TokenSummaryComponent.Token.Portfolio(cryptoCurrency = currency)

    private fun marketToken(currency: CryptoCurrency) = TokenSummaryComponent.Token.Market(
        cryptoCurrencyRawId = currency.id.rawCurrencyId!!,
        symbol = currency.symbol,
        title = currency.name,
        tangemIconUrl = "",
    )

    private fun holding(
        walletId: UserWalletId = WALLET_ID,
        reason: ScenarioUnavailabilityReason = ScenarioUnavailabilityReason.None,
    ): SwapHolding {
        val wallet = MockUserWalletFactory.create().copy(walletId = walletId)
        val account = MockAccounts.createAccount(derivationIndex = 1, userWalletId = walletId)
        val portfolio = mockk<AccountStatus.Personal> { every { this@mockk.account } returns account }

        return SwapHolding(
            entry = TokenSelectorEntry(
                wallet = wallet,
                account = portfolio,
                currencyStatus = CryptoCurrencyStatus(
                    currency = ethereum,
                    value = CryptoCurrencyStatus.Loaded(
                        amount = BigDecimal.ONE,
                        fiatAmount = BigDecimal.ONE,
                        fiatRate = BigDecimal.ONE,
                        priceChange = BigDecimal.ZERO,
                        hasCurrentNetworkTransactions = false,
                        pendingTransactions = emptySet(),
                        networkAddress = mockk(relaxed = true),
                        sources = CryptoCurrencyStatus.Sources(),
                    ),
                ),
            ),
            unavailabilityReason = reason,
        )
    }

    private fun createModel(
        testScope: TestScope,
        token: TokenSummaryComponent.Token,
        selectedPeriodId: String? = null,
        selectedAccountIds: Set<AccountId>? = null,
    ): TokenSummaryModel {
        val testDispatcher = StandardTestDispatcher(testScope.testScheduler)

        return TokenSummaryModel(
            paramsContainer = MutableParamsContainer(
                TokenSummaryComponent.Params(
                    token = token,
                    selectedTokenPeriodId = selectedPeriodId,
                    selectedAccountIds = selectedAccountIds,
                    callbacks = object : TokenSummaryComponent.TokenSummaryModelCallbacks {
                        override fun onDismiss() {
                            dismissCount++
                        }

                        override fun onMarketDataClick(currency: CryptoCurrency) {
                            marketDataClicks += currency
                        }
                    },
                ),
            ),
            dispatchers = TestingCoroutineDispatcherProvider(
                main = testDispatcher,
                mainImmediate = testDispatcher,
                io = testDispatcher,
                default = testDispatcher,
                single = testDispatcher,
            ),
            router = router,
            messageSender = messageSender,
            fetchCoinIndicatorsUseCase = fetchCoinIndicatorsUseCase,
            addToPortfolioManagerFactory = addToPortfolioManagerFactory,
            analyticsEventHandler = analyticsEventHandler,
            getSelectedAppCurrencyUseCase = getSelectedAppCurrencyUseCase,
            getTokenFullQuotesUseCase = getTokenFullQuotesUseCase,
            tokenOutlookVariantSupplier = tokenOutlookVariantSupplier,
            getCoinIndicatorsUpdatesUseCase = getCoinIndicatorsUpdatesUseCase,
            swapHoldingsDelegateFactory = swapHoldingsDelegateFactory,
            forYouFeatureToggles = forYouFeatureToggles,
        ).also { model = it }
    }

    private companion object {
        val WALLET_ID = UserWalletId("01")
        val OTHER_WALLET_ID = UserWalletId("02")
        val QUOTES = TokenQuotes(
            currentPrice = BigDecimal("2000"),
            h24ChangePercent = BigDecimal("1.5"),
            weekChangePercent = BigDecimal("-3"),
            monthChangePercent = null,
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        )
    }
}