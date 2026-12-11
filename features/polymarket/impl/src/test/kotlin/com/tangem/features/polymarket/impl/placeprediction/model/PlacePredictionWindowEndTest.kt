package com.tangem.features.polymarket.impl.placeprediction.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.Model
import com.tangem.domain.polymarket.model.PolymarketCryptoNextWindow
import com.tangem.domain.polymarket.model.PolymarketCryptoWindow
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.usecase.WINDOW_END_CHECK_MILLIS
import com.tangem.features.polymarket.impl.common.analytics.PredictionsAnalytics
import com.tangem.features.polymarket.impl.navigation.PolymarketRoute
import com.tangem.features.polymarket.impl.placeprediction.entity.PlaceActionUM
import com.tangem.features.polymarket.impl.placeprediction.entity.PredictionNotificationUM
import com.tangem.features.polymarket.impl.placeprediction.entity.SubmitUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PlacePredictionWindowEndTest : PlacePredictionModelTestBase() {

    private var clockSkewMillis = 0L

    @BeforeEach
    fun resetClock() {
        clockSkewMillis = 0L
    }

    @Test
    fun `GIVEN an order on a running window WHEN the window ends THEN the form closes and names the live window`() =
        runWindowTest {
            // Arrange
            useWindow()
            val model = openQuotedOrder()
            assertThat(model.uiState.value.placeAction).isEqualTo(PlaceActionUM.Ready)

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.placeAction).isEqualTo(PlaceActionUM.Unavailable)
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
        }

    @Test
    fun `GIVEN the window has ended WHEN time goes on THEN nothing more is priced or quoted`() = runWindowTest {
        // Arrange
        useWindow()
        val quoted = mutableListOf<Long>()
        coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
            quoted += testScheduler.currentTime
            createQuote().right()
        }
        openQuotedOrder()
        advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
        runCurrent()
        val quotedByTheEnd = quoted.size

        // Act
        advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 5)
        runCurrent()

        // Assert
        assertThat(quotedByTheEnd).isGreaterThan(0)
        assertThat(quoted).hasSize(quotedByTheEnd)
    }

    @Test
    fun `GIVEN the window has ended WHEN the amount is changed THEN it is not quoted`() = runWindowTest {
        // Arrange
        useWindow()
        val quotedAmounts = mutableListOf<String>()
        coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
            quotedAmounts += secondArg<PredictionOrderQuoteRequest>().amount.toPlainString()
            createQuote().right()
        }
        val model = openQuotedOrder()
        advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
        runCurrent()

        // Act
        model.onAmountChange(value = "25")
        advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)
        runCurrent()

        // Assert
        assertThat(quotedAmounts).doesNotContain("25")
        assertThat(quotedAmounts).contains("10")
    }

    @Test
    fun `GIVEN a window that has already ended WHEN the order opens THEN it is closed at once and never priced`() =
        runWindowTest {
            // Arrange
            useWindow(leftMillis = 0)

            // Act
            val model = createOrderModel(testScope = this)
            runCurrent()
            model.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
            coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
            coVerify(exactly = 0) { getQuoteUseCase(any(), request = any()) }
        }

    @Test
    fun `GIVEN the crypto toggle is off WHEN the window ends THEN the order is placed as before`() = runWindowTest {
        // Arrange
        useWindow(isToggleOn = false)
        val model = openQuotedOrder()
        advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
        runCurrent()

        // Act
        model.tapPlace()
        runCurrent()

        // Assert
        assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.MarketClosed)
        coVerify(exactly = 1) { placeOrderUseCase(any(), any(), any(), any()) }
    }

    @Test
    fun `GIVEN the window ends while the order is being signed WHEN signed THEN it is not sent and nothing fails`() =
        runWindowTest {
            // Arrange
            useWindow()
            coEvery { signOrderInteractor(request = any()) } coAnswers {
                delay(timeMillis = WINDOW_LEFT_MILLIS)
                SIGNED_ORDER.right()
            }
            val model = openQuotedOrder()

            // Act
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            coVerify(exactly = 1) { signOrderInteractor(request = match { it.closesAtMillis == WINDOW_END_MILLIS }) }
            coVerify(exactly = 0) { placeOrderUseCase(any(), any(), any(), any()) }
            verify(exactly = 0) { messageSender.send(any()) }
            assertThat(state.submit).isEqualTo(SubmitUM.Idle)
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
        }

    @Test
    fun `GIVEN the live window is named while an order is being signed WHEN it is chosen THEN the order stays`() =
        runWindowTest {
            // Arrange
            useWindow()
            coEvery { signOrderInteractor(request = any()) } coAnswers {
                delay(timeMillis = WINDOW_LEFT_MILLIS * 2)
                SIGNED_ORDER.right()
            }
            val model = openQuotedOrder()
            model.tapPlace()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Act
            model.onLiveMarketClick()

            // Assert
            assertThat(model.uiState.value.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
            verify(exactly = 0) { router.replaceCurrent(any(), any()) }
        }

    @Test
    fun `GIVEN the clock is found past the end WHEN the screen comes back THEN the form closes without a quote`() =
        runWindowTest {
            // Arrange
            useWindow()
            val quotedAt = mutableListOf<Long>()
            coEvery { getQuoteUseCase(any(), request = any()) } coAnswers {
                quotedAt += testScheduler.currentTime
                createQuote().right()
            }
            val model = openQuotedOrder()
            model.onPause()
            val quotedBefore = quotedAt.size
            clockSkewMillis = WINDOW_LEFT_MILLIS

            // Act
            model.onResume()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(model.uiState.value.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
            assertThat(quotedAt).hasSize(quotedBefore)
        }

    @Test
    fun `GIVEN the clock is corrected past the end WHEN a second passes on the open screen THEN the form closes`() =
        runWindowTest {
            // Arrange
            useWindow()
            val model = openQuotedOrder()
            clockSkewMillis = WINDOW_LEFT_MILLIS

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_END_CHECK_MILLIS)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
        }

    @Test
    fun `GIVEN a sale on a window that ended WHEN the screen comes back and reads the position THEN it stays closed`() =
        runWindowTest {
            // Arrange
            useWindow()
            val model = createOrderModel(testScope = this, params = SELL_PARAMS)
            runCurrent()
            model.onResume()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)

            // Act
            model.onPause()
            model.onResume()
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.isMarketAcceptingOrders).isTrue()
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.placeAction).isEqualTo(PlaceActionUM.Unavailable)
            assertThat(state.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
        }

    @Test
    fun `GIVEN a sale told its window's end and an event not read yet WHEN placed THEN the order carries the end`() =
        runWindowTest {
            // Arrange
            useWindow()
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { awaitCancellation() }
            coEvery { getQuoteUseCase(any(), request = any()) } returns createSellQuote().right()
            val model = createOrderModel(testScope = this, params = WINDOW_SELL_PARAMS)
            runCurrent()
            model.onResume()
            model.onAmountChange(value = "12.80")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            coVerify(exactly = 1) { signOrderInteractor(request = match { it.closesAtMillis == WINDOW_END_MILLIS }) }
        }

    @Test
    fun `GIVEN a sale told its window's end and an event not read yet WHEN the window ends THEN the form closes`() =
        runWindowTest {
            // Arrange
            useWindow()
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { awaitCancellation() }
            val model = createOrderModel(testScope = this, params = WINDOW_SELL_PARAMS)
            runCurrent()
            model.onResume()

            // Act
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.placeAction).isEqualTo(PlaceActionUM.Unavailable)
            assertThat(state.liveWindowEventId).isNull()
        }

    @Test
    fun `GIVEN a sale told an end that has passed WHEN it opens THEN it is closed at once and never priced`() =
        runWindowTest {
            // Arrange
            useWindow(leftMillis = 0)
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { awaitCancellation() }

            // Act
            val model = createOrderModel(testScope = this, params = WINDOW_SELL_PARAMS)
            runCurrent()
            model.onResume()
            advanceTimeBy(delayTimeMillis = QUOTE_POLL_INTERVAL_MILLIS * 2)
            runCurrent()

            // Assert
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
            coVerify(exactly = 0) { getPriceUseCase(assetId = any(), side = any()) }
            coVerify(exactly = 0) { getQuoteUseCase(any(), request = any()) }
        }

    @Test
    fun `GIVEN a sale closed by the end it was told WHEN its event is read afterwards THEN the live window is named`() =
        runWindowTest {
            // Arrange
            useWindow()
            val event = CompletableDeferred<PolymarketEvent>()
            coEvery { getEventUseCase(any(), eventId = EVENT_ID) } coAnswers { event.await().right() }
            val model = createOrderModel(testScope = this, params = WINDOW_SELL_PARAMS)
            runCurrent()
            model.onResume()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()
            assertThat(model.uiState.value.liveWindowEventId).isNull()

            // Act
            event.complete(windowEvent())
            runCurrent()

            // Assert
            val state = model.uiState.value
            assertThat(state.notifications).contains(PredictionNotificationUM.MarketClosed)
            assertThat(state.liveWindowEventId).isEqualTo(NEXT_EVENT_ID)
        }

    @Test
    fun `GIVEN the crypto toggle is off WHEN a sale is told an end that has passed THEN it is quoted as before`() =
        runWindowTest {
            // Arrange
            useWindow(leftMillis = 0, isToggleOn = false)

            // Act
            val model = createOrderModel(testScope = this, params = WINDOW_SELL_PARAMS)
            runCurrent()
            model.onResume()
            runCurrent()

            // Assert
            assertThat(model.uiState.value.notifications).doesNotContain(PredictionNotificationUM.MarketClosed)
            coVerify(atLeast = 1) { getQuoteUseCase(any(), request = any()) }
        }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN what the backend told of the windows WHEN the window is over THEN the live one is named by it`(
        model: LiveModel,
    ) = runWindowTest {
        // Arrange
        useWindow(
            leftMillis = model.leftMillis,
            event = windowEvent(nextWindows = model.nextWindows, liveEventId = model.namedLiveId),
        )
        val order = createOrderModel(testScope = this)
        runCurrent()
        order.onResume()

        // Act
        advanceTimeBy(delayTimeMillis = model.leftMillis.coerceAtLeast(0))
        runCurrent()

        // Assert
        assertThat(order.uiState.value.liveWindowEventId).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LiveModel(leftMillis = WINDOW_LEFT_MILLIS, nextWindows = emptyList(), namedLiveId = "earlier", expected = null),
        LiveModel(leftMillis = WINDOW_LEFT_MILLIS, nextWindows = emptyList(), namedLiveId = EVENT_ID, expected = null),
        LiveModel(leftMillis = 0, nextWindows = emptyList(), namedLiveId = "later", expected = "later"),
        LiveModel(leftMillis = 0, nextWindows = emptyList(), namedLiveId = EVENT_ID, expected = null),
        LiveModel(
            leftMillis = -(WINDOW_MILLIS + WINDOW_LEFT_MILLIS),
            nextWindows = listOf(nextWindow(id = NEXT_EVENT_ID, index = 0), nextWindow(id = "after-next", index = 1)),
            namedLiveId = "later",
            expected = "after-next",
        ),
    )

    @Test
    fun `GIVEN the live window is named WHEN it is chosen THEN its event takes the place of the order`() =
        runWindowTest {
            // Arrange
            useWindow()
            val model = openQuotedOrder()
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Act
            model.onLiveMarketClick()

            // Assert
            verify(exactly = 1) {
                router.replaceCurrent(
                    PolymarketRoute.EventDetails(
                        eventId = NEXT_EVENT_ID,
                        userWalletId = USER_WALLET_ID,
                        analyticsEvent = PredictionsAnalytics.EventProperties(id = NEXT_EVENT_ID),
                    ),
                    any(),
                )
            }
        }

    @Test
    fun `GIVEN no window follows WHEN the window ends THEN no live window is offered`() = runWindowTest {
        // Arrange
        useWindow(event = windowEvent(nextWindows = emptyList(), liveEventId = "earlier"))
        val model = openQuotedOrder()

        // Act
        advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
        runCurrent()
        model.onLiveMarketClick()

        // Assert
        assertThat(model.uiState.value.liveWindowEventId).isNull()
        verify(exactly = 0) { router.replaceCurrent(any(), any()) }
    }

    @Test
    fun `GIVEN an order taken to the summary step WHEN it is confirmed after the window ended THEN it is not signed`() =
        runWindowTest {
            // Arrange
            useWindow()
            val amountModel = createAmountModel(testScope = this)
            runCurrent()
            amountModel.onResume()
            amountModel.onAmountChange(value = "10")
            advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
            val model = createSummaryModel(testScope = this, amountModel = amountModel)
            advanceTimeBy(delayTimeMillis = WINDOW_LEFT_MILLIS)
            runCurrent()

            // Act
            model.tapPlace()
            runCurrent()

            // Assert
            coVerify(exactly = 0) { signOrderInteractor(request = any()) }
            verify(exactly = 0) { messageSender.send(any()) }
            assertThat(model.uiState.value.notifications).contains(PredictionNotificationUM.MarketClosed)
        }

    private fun TestScope.useWindow(
        leftMillis: Long = WINDOW_LEFT_MILLIS,
        isToggleOn: Boolean = true,
        event: PolymarketEvent = windowEvent(),
    ) {
        val startMillis = WINDOW_END_MILLIS - leftMillis
        serverNowMillis = { startMillis + testScheduler.currentTime + clockSkewMillis }
        every { featureToggles.isPolymarketCryptoUpDownEnabled } returns isToggleOn
        coEvery { getEventUseCase(any(), eventId = EVENT_ID) } returns event.right()
        coEvery { placeOrderUseCase(any(), any(), any(), any()) } returns createPlaceResult().right()
    }

    private fun TestScope.openQuotedOrder(): PlacePredictionOrderModel {
        val model = createOrderModel(testScope = this)
        runCurrent()
        model.onResume()
        model.onAmountChange(value = "10")
        advanceTimeBy(delayTimeMillis = QUOTE_DEBOUNCE_MILLIS + 1)
        return model
    }

    private fun windowEvent(
        nextWindows: List<PolymarketCryptoNextWindow> = listOf(nextWindow(id = NEXT_EVENT_ID, index = 0)),
        liveEventId: String? = EVENT_ID,
    ): PolymarketEvent = createEvent().copy(
        cryptoWindow = PolymarketCryptoWindow(
            start = Instant.ofEpochMilli(WINDOW_END_MILLIS - WINDOW_MILLIS),
            end = Instant.ofEpochMilli(WINDOW_END_MILLIS),
            priceFeed = null,
            priceToBeat = null,
            finalPrice = null,
            nextWindows = nextWindows,
            liveEventId = liveEventId,
        ),
    )

    data class LiveModel(
        val leftMillis: Long,
        val nextWindows: List<PolymarketCryptoNextWindow>,
        val namedLiveId: String?,
        val expected: String?,
    )

    private fun runWindowTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            models.forEach(Model::onDestroy)
            models.clear()
        }
    }

    private companion object {
        const val WINDOW_MILLIS = 300_000L
        const val WINDOW_END_MILLIS = 1_800_000_300_000L
        const val WINDOW_LEFT_MILLIS = 30_000L
        const val NEXT_EVENT_ID = "event-next"
        val WINDOW_SELL_PARAMS = SELL_PARAMS.copy(closesAtMillis = WINDOW_END_MILLIS)

        /** The window that follows the order's one after [index] more windows. */
        fun nextWindow(id: String, index: Int) = PolymarketCryptoNextWindow(
            eventId = id,
            start = Instant.ofEpochMilli(WINDOW_END_MILLIS + index * WINDOW_MILLIS),
            end = Instant.ofEpochMilli(WINDOW_END_MILLIS + (index + 1) * WINDOW_MILLIS),
        )
    }
}