package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.polymarket.model.PolymarketBridgeError
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.PolymarketOutcomePresentation
import com.tangem.features.polymarket.impl.common.outcomeAccent
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.placeprediction.PlacePredictionComponent
import com.tangem.features.polymarket.impl.placeprediction.entity.OrderSideUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PlacePredictionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.QuoteUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SellPositionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SharesProceedsUM
import com.tangem.features.polymarket.impl.placeprediction.entity.isReadyToPlace
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetPositionTransformer
import com.tangem.features.polymarket.impl.placeprediction.model.transformers.SetWindowEndedTransformer
import com.tangem.features.polymarket.impl.soccer.model.soccerEvent
import com.tangem.features.polymarket.impl.soccer.model.soccerPickerCard
import com.tangem.features.polymarket.impl.soccer.model.threeWayCard
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PlacePredictionQuoteEngineTest : PlacePredictionModelTestBase() {

    private val engineJob = SupervisorJob()

    @AfterEach
    fun cancelEngine() {
        engineJob.cancel()
    }

    @Test
    fun `GIVEN balances shown WHEN the user hides them THEN the order state is marked hidden`() = runTest {
        // Arrange
        val (_, uiState) = createEngine()
        advanceUntilIdle()
        val wasHidden = uiState.value.isBalanceHidden

        // Act
        isBalanceHidden.value = true
        advanceUntilIdle()

        // Assert
        assertThat(wasHidden).isFalse()
        assertThat(uiState.value.isBalanceHidden).isTrue()
    }

    @Test
    fun `GIVEN engine held WHEN resumed THEN no source is re-read`() = runTest {
        // Arrange
        stubFailedResumeSources()
        val (engine, _) = createEngine()
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)

            // Assert
            coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
            coVerify(exactly = 0) { getQuoteUseCase(userWalletId = any(), request = any()) }
            coVerify(exactly = 1) { checkGeoblockUseCase() }
            coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
            verify(exactly = 0) { balancePoller.subscribe(userWalletId = any()) }
        }

        engine.onPause()
    }

    @Test
    fun `GIVEN sell engine held WHEN resumed THEN position not reloaded`() = runTest {
        // Arrange
        val (engine, _) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)

            // Assert
            coVerify(exactly = 1) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }
        }

        engine.onPause()
    }

    @Test
    fun `GIVEN engine resumed while held WHEN hold ends THEN sources re-read once AND loop restarts`() = runTest {
        // Arrange
        stubFailedResumeSources()
        val (engine, _) = createEngine()
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.onResume()
            runCurrent()
        }
        runCurrent()

        // Assert
        coVerify(exactly = 1) { getPriceUseCase(assetId = any(), side = any()) }
        coVerify(exactly = 2) { checkGeoblockUseCase() }
        coVerify(exactly = 2) { refreshRequisites(USER_WALLET_ID) }
        verify(exactly = 1) { balancePoller.subscribe(userWalletId = USER_WALLET_ID) }

        engine.onPause()
    }

    @Test
    fun `GIVEN sell engine resumed while held WHEN hold ends THEN position reloaded`() = runTest {
        // Arrange
        val (engine, _) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.onResume()
            runCurrent()
        }
        runCurrent()

        // Assert
        coVerify(exactly = 2) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }

        engine.onPause()
    }

    @Test
    fun `GIVEN sell engine resumed before hold WHEN hold ends THEN position not re-read`() = runTest {
        // Arrange
        val (engine, _) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()
        engine.onResume()
        runCurrent()

        // Act
        engine.holdDuring { runCurrent() }
        runCurrent()

        // Assert
        coVerify(exactly = 2) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }

        engine.onPause()
    }

    @Test
    fun `GIVEN engine resumed WHEN held THEN balance polling pauses until the hold ends`() = runTest {
        // Arrange
        val activePolls = MutableStateFlow(0)
        every { balancePoller.subscribe(userWalletId = USER_WALLET_ID) } returns flow<Nothing> { awaitCancellation() }
            .onStart { activePolls.update { it + 1 } }
            .onCompletion { activePolls.update { it - 1 } }
        val (engine, _) = createEngine()
        advanceUntilIdle()
        engine.onResume()
        runCurrent()

        // Act
        val pollsDuringHold = engine.holdDuring {
            runCurrent()
            activePolls.value
        }
        runCurrent()

        // Assert
        assertThat(pollsDuringHold).isEqualTo(0)
        assertThat(activePolls.value).isEqualTo(1)

        engine.onPause()
    }

    @Test
    fun `GIVEN resumed engine WHEN held THEN loop pauses AND one loop resumes after`() = runTest {
        // Arrange
        val (engine, _) = createEngine()
        advanceUntilIdle()
        engine.onResume()
        runCurrent()

        // Act
        engine.holdDuring {
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)

            // Assert
            coVerify(exactly = 1) { getPriceUseCase(assetId = any(), side = any()) }
        }
        runCurrent()
        coVerify(exactly = 2) { getPriceUseCase(assetId = any(), side = any()) }
        advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS + 1)
        coVerify(exactly = 3) { getPriceUseCase(assetId = any(), side = any()) }
        coVerify(exactly = 0) { getQuoteUseCase(userWalletId = any(), request = any()) }

        engine.onPause()
    }

    @Test
    fun `GIVEN resumed engine WHEN held block throws THEN engine released`() = runTest {
        // Arrange
        val (engine, _) = createEngine()
        advanceUntilIdle()
        engine.onResume()
        runCurrent()

        // Act
        val failure = runCatching { engine.holdDuring { error("Submission failed") } }.exceptionOrNull()
        runCurrent()

        // Assert
        assertThat(failure).isInstanceOf(IllegalStateException::class.java)
        coVerify(exactly = 2) { getPriceUseCase(assetId = any(), side = any()) }

        engine.onPause()
    }

    @Test
    fun `GIVEN paused engine WHEN hold ends THEN nothing requested`() = runTest {
        // Arrange
        stubFailedResumeSources()
        val (engine, _) = createEngine()
        advanceUntilIdle()

        // Act
        engine.holdDuring { runCurrent() }
        runCurrent()

        // Assert
        coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
        coVerify(exactly = 1) { checkGeoblockUseCase() }
        coVerify(exactly = 1) { refreshRequisites(USER_WALLET_ID) }
        verify(exactly = 0) { balancePoller.subscribe(userWalletId = any()) }
    }

    @Test
    fun `GIVEN sell position lost and engine held WHEN quote retried THEN position not reloaded`() = runTest {
        // Arrange
        coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns null.right()
        val (engine, uiState) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.retryQuote()
            advanceUntilIdle()
        }

        // Assert
        assertThat((uiState.value.order as OrderSideUM.Sell).position).isEqualTo(SellPositionUM.NotHeld)
        coVerify(exactly = 1) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }
    }

    @Test
    fun `GIVEN buy engine WHEN an amount is quoted THEN the market and quote are requested for the order wallet`() =
        runTest {
            // Arrange
            val (engine, _) = createEngine()
            advanceUntilIdle()
            engine.onResume()

            // Act
            engine.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Assert
            coVerify { getEventUseCase(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) }
            coVerify { getQuoteUseCase(userWalletId = USER_WALLET_ID, request = any()) }

            engine.onPause()
        }

    @Test
    fun `GIVEN placeable quote and engine held WHEN prepared THEN nothing returned`() = runTest {
        // Arrange
        val (engine, uiState) = createEngine()
        advanceUntilIdle()
        engine.onResume()
        engine.onAmountChange(value = "10")
        advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
        assertThat(uiState.value.isReadyToPlace).isTrue()

        // Act
        val prepared = engine.holdDuring { engine.prepare() }

        // Assert
        assertThat(prepared).isNull()

        engine.onPause()
    }

    @Test
    fun `GIVEN engine held WHEN balance changes THEN balance applied live`() = runTest {
        // Arrange
        val (engine, uiState) = createEngine()
        advanceUntilIdle()

        // Act
        val balance = engine.holdDuring {
            statusFlow.value = activeStatus(balance = BigDecimal("50"))
            advanceUntilIdle()
            (uiState.value.order as OrderSideUM.Buy).balance
        }

        // Assert
        assertThat(balance).isEqualTo(BigDecimal("50"))
    }

    @Test
    fun `GIVEN engine held WHEN funding window opens THEN awaiting funds applied live`() = runTest {
        // Arrange
        val (engine, uiState) = createEngine()
        advanceUntilIdle()

        // Act
        val isAwaitingFunds = engine.holdDuring {
            awaitingFundsFlow.value = true
            advanceUntilIdle()
            uiState.value.isAwaitingFunds
        }

        // Assert
        assertThat(isAwaitingFunds).isTrue()
    }

    @Test
    fun `GIVEN sell market ends late evening Eastern WHEN engine starts THEN resolution date is the market end`() =
        runTest {
            // Arrange
            val marketEnd = Instant.parse("2028-11-08T04:59:00Z")
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createPolymarketEvent(
                id = EVENT_ID,
                markets = listOf(
                    createPolymarketMarket(
                        id = MARKET_ID,
                        conditionId = CONDITION_ID,
                        eventId = EVENT_ID,
                        endDate = marketEnd.toString(),
                    ),
                ),
            ).right()

            // Act
            val (_, uiState) = createEngine(params = SELL_PARAMS)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.resolutionDateMillis).isEqualTo(marketEnd.toEpochMilli())
        }

    @Test
    fun `GIVEN sell resolution date read WHEN position reloaded THEN the event is not read again`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns createPolymarketEvent(
            id = EVENT_ID,
            markets = listOf(
                createPolymarketMarket(
                    id = MARKET_ID,
                    conditionId = CONDITION_ID,
                    eventId = EVENT_ID,
                    endDate = "2028-11-08T04:59:00Z",
                ),
            ),
        ).right()
        val (engine, _) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Act
        engine.holdDuring {
            engine.onResume()
            runCurrent()
        }
        runCurrent()

        // Assert
        coVerify(exactly = 2) { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) }
        coVerify(exactly = 1) { getEventUseCase(any(), eventId = EVENT_ID) }

        engine.onPause()
    }

    @Test
    fun `GIVEN sell event read fails WHEN engine starts THEN resolution date is hidden`() = runTest {
        // Arrange
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns PolymarketEventError.Network.left()

        // Act
        val (_, uiState) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Assert
        assertThat(uiState.value.market.resolutionDateMillis).isNull()
    }

    @Test
    fun `GIVEN buy opened with a loaded market WHEN engine starts THEN market is shown without an event request`() =
        runTest {
            // Arrange
            val market = createEvent().markets.single().copy(eventId = "child-event", title = "Spread -1.5")
            val params = BUY_PARAMS.copy(eventId = "child-event", market = market)

            // Act
            val (_, uiState) = createEngine(params = params)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.title).isEqualTo("Spread -1.5")
            assertThat(uiState.value.market.outcomeTitle).isEqualTo(stringReference("Yes"))
            coVerify(exactly = 0) { getEventUseCase(any(), eventId = any()) }
        }

    @Test
    fun `GIVEN a position of a match's child event WHEN sale starts THEN resolution date is read off the match`() =
        runTest {
            // Arrange
            val end = Instant.parse("2026-12-01T20:00:00Z")
            val market = createEvent().markets.single().copy(endDate = end.toString())
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } returns
                createPosition().copy(parentEventId = "match").right()
            coEvery { getSoccerEventUseCase(USER_WALLET_ID, "match") } returns
                soccerEvent(listOf(threeWayCard().copy(markets = listOf(market)))).right()

            // Act
            val (_, uiState) = createEngine(params = SELL_PARAMS)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.resolutionDateMillis).isEqualTo(end.toEpochMilli())
            coVerify(exactly = 0) { getEventUseCase(any(), eventId = any()) }
        }

    @Test
    fun `GIVEN buy opened with spread presentation WHEN engine starts THEN header uses overridden title and accent`() =
        runTest {
            // Arrange
            val favorite = createPolymarketOutcome(assetId = "not-asset", title = "Nottingham Forest FC")
            val underdog = createPolymarketOutcome(assetId = "hul-asset", title = "Hull City AFC")
            val market = createPolymarketMarket(
                id = "spread-1",
                eventId = "child-event",
                title = "Spread: Nottingham Forest FC (-1.5)",
                sportsMarketType = "spreads",
                outcomes = listOf(favorite, underdog),
            ).copy(line = BigDecimal("-1.5"))
            val params = BUY_PARAMS.copy(
                eventId = "child-event",
                marketId = "spread-1",
                assetId = "hul-asset",
                market = market,
                outcomePresentation = PolymarketOutcomePresentation(
                    title = stringReference("HUL +1.5"),
                    accent = PolymarketOutcomeAccent.Info,
                ),
            )

            // Act
            val (_, uiState) = createEngine(params = params)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.outcomeTitle).isEqualTo(stringReference("HUL +1.5"))
            assertThat(uiState.value.market.outcomeAccent).isEqualTo(PolymarketOutcomeAccent.Info)
        }

    @Test
    fun `GIVEN buy opened for spread market without presentation WHEN engine starts THEN header appends spread line`() =
        runTest {
            // Arrange
            val favorite = createPolymarketOutcome(assetId = "not-asset", title = "Nottingham Forest FC")
            val underdog = createPolymarketOutcome(assetId = "hul-asset", title = "Hull City AFC")
            val market = createPolymarketMarket(
                id = "spread-1",
                eventId = "child-event",
                title = "Spread: Nottingham Forest FC (-1.5)",
                sportsMarketType = "spreads",
                outcomes = listOf(favorite, underdog),
            ).copy(line = BigDecimal("-1.5"))
            val params = BUY_PARAMS.copy(
                eventId = "child-event",
                marketId = "spread-1",
                assetId = "hul-asset",
                market = market,
            )

            // Act
            val (_, uiState) = createEngine(params = params)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.outcomeTitle).isEqualTo(stringReference("Hull City AFC +1.5"))
        }

    @Test
    fun `GIVEN sell of spreads child position without presentation WHEN match loads THEN header updates chip`() =
        runTest {
            // Arrange
            val rawCard = soccerPickerCard()
            val spreadsCard = rawCard.copy(
                markets = rawCard.markets.map { market ->
                    market.copy(
                        outcomes = listOf(
                            createPolymarketOutcome(assetId = "${market.id}-right", title = "Nottingham Forest FC"),
                            createPolymarketOutcome(assetId = "${market.id}-left", title = "Hull City AFC"),
                        ),
                    )
                },
            )
            val sellPosition = createPosition().copy(
                id = POSITION_ID.copy(assetId = "p1-left"),
                marketId = "p1",
                parentEventId = "match",
                outcome = "Hull City AFC",
                outcomeIndex = 1,
            )
            val sellParams = SELL_PARAMS.copy(positionId = sellPosition.id, marketId = "p1")
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = sellPosition.id) } returns
                sellPosition.right()
            coEvery { getSoccerEventUseCase(USER_WALLET_ID, "match") } returns
                soccerEvent(listOf(spreadsCard)).right()

            // Act
            val (_, uiState) = createEngine(params = sellParams)
            advanceUntilIdle()

            // Assert
            assertThat(uiState.value.market.outcomeTitle).isEqualTo(stringReference("HOM +1.5"))
            assertThat(uiState.value.market.outcomeAccent).isEqualTo(PolymarketOutcomeAccent.Info)
        }

    @Test
    fun `GIVEN sell engine WHEN funding window opens THEN awaiting funds is not applied`() = runTest {
        // Arrange
        awaitingFundsFlow.value = true

        // Act
        val (_, uiState) = createEngine(params = SELL_PARAMS)
        advanceUntilIdle()

        // Assert
        assertThat(uiState.value.isAwaitingFunds).isFalse()
        assertThat(uiState.value.notifications).isEmpty()
    }

    @Test
    fun `GIVEN sell engine while position is loading WHEN opened THEN proceeds stays loading with no banners`() =
        runTest {
            // Arrange
            coEvery { positionsRepository.getPosition(addresses = ADDRESSES, id = POSITION_ID) } coAnswers {
                awaitCancellation()
            }

            // Act
            val (_, uiState) = createEngine(params = SELL_PARAMS)
            runCurrent()

            // Assert
            val order = uiState.value.order as OrderSideUM.Sell
            assertThat(order.position).isEqualTo(SellPositionUM.Loading)
            assertThat(order.proceeds).isEqualTo(SharesProceedsUM.Loading)
            assertThat(uiState.value.notifications).isEmpty()
        }

    @Test
    fun `GIVEN sell engine WHEN position loads THEN quote moves straight to loading without dropping proceeds`() =
        runTest {
            // Arrange
            val (_, uiState) = createEngine(params = SELL_PARAMS)

            // Act
            advanceUntilIdle()

            // Assert
            val order = uiState.value.order as OrderSideUM.Sell
            assertThat(order.position).isInstanceOf(SellPositionUM.Held::class.java)
            assertThat(uiState.value.quote).isEqualTo(QuoteUM.Loading)
            assertThat(order.proceeds).isEqualTo(SharesProceedsUM.Loading)
        }

    @Test
    fun `GIVEN loading quote WHEN window ends THEN quote is cleared so proceeds stops shimmering`() {
        // Arrange
        val state = SetPositionTransformer(position = createPosition())
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Act
        val ended = SetWindowEndedTransformer(liveWindowEventId = null).transform(state)

        // Assert
        assertThat(ended.quote).isEqualTo(QuoteUM.Empty)
        assertThat((ended.order as OrderSideUM.Sell).proceeds).isEqualTo(SharesProceedsUM.Unavailable)
    }

    @Test
    fun `GIVEN window already ended WHEN sell position arrives THEN quote stays empty`() {
        // Arrange
        val ended = SetWindowEndedTransformer(liveWindowEventId = null)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Act
        val updated = SetPositionTransformer(position = createPosition()).transform(ended)

        // Assert
        assertThat(updated.quote).isEqualTo(QuoteUM.Empty)
        assertThat((updated.order as OrderSideUM.Sell).proceeds).isEqualTo(SharesProceedsUM.Unavailable)
    }

    @Test
    fun `GIVEN sell shows the match pick WHEN position is re-read without a presentation THEN the pick stays`() {
        // Arrange
        val pick = PolymarketOutcomePresentation(
            title = stringReference("ARS"),
            accent = PolymarketOutcomeAccent.Error,
        )
        val shown = SetPositionTransformer(position = createPosition(), outcomePresentation = pick)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Act
        val reread = SetPositionTransformer(position = createPosition(size = BigDecimal.TEN)).transform(shown)

        // Assert
        assertThat(reread.market.outcomeTitle).isEqualTo(stringReference("ARS"))
        assertThat(reread.market.outcomeAccent).isEqualTo(PolymarketOutcomeAccent.Error)
    }

    @Test
    fun `GIVEN sell shows no outcome yet WHEN position arrives THEN the position outcome is shown`() {
        // Arrange
        val position = createPosition()

        // Act
        val state = SetPositionTransformer(position = position)
            .transform(PlacePredictionUM.initial(side = PredictionOrderSide.SELL))

        // Assert
        assertThat(state.market.outcomeTitle).isEqualTo(stringReference(position.outcome))
        assertThat(state.market.outcomeAccent).isEqualTo(position.outcomeAccent)
    }

    private fun stubFailedResumeSources() {
        coEvery { checkGeoblockUseCase() } returns PolymarketOnboardingError.Network.left()
        coEvery { refreshRequisites(USER_WALLET_ID) } returns PolymarketBridgeError.Unavailable.left()
    }

    private fun TestScope.createEngine(
        params: PlacePredictionComponent.Params = BUY_PARAMS,
    ): Pair<PlacePredictionQuoteEngine, MutableStateFlow<PlacePredictionUM>> {
        val dispatchers = createTestingCoroutineDispatcherProvider()
        val uiState = MutableStateFlow(PlacePredictionUM.initial(side = params.side))
        val engine = createQuoteEngineFactory(dispatchers = dispatchers).create(
            params = params,
            uiState = uiState,
            scope = CoroutineScope(dispatchers.mainImmediate + engineJob),
        )
        return engine to uiState
    }

    private companion object {
        const val QUOTE_MILLIS = 1_000L
    }
}