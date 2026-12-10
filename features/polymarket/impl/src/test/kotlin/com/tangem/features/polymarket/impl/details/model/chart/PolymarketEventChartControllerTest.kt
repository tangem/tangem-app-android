package com.tangem.features.polymarket.impl.details.model.chart

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketHistoryToken
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketPriceHistoryError
import com.tangem.domain.polymarket.model.PolymarketPriceHistoryQuery
import com.tangem.domain.polymarket.model.PolymarketPriceInterval
import com.tangem.domain.polymarket.model.PolymarketPricePoint
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.domain.polymarket.usecase.GetPolymarketPriceHistoryUseCase
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.createSoccerMatchTeams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketEventChartControllerTest {
    private val getHistory: GetPolymarketPriceHistoryUseCase = mockk()
    private val event = createPolymarketEvent(startDate = Instant.ofEpochMilli(NOW - TEN_DAYS).toString())
    private val history = listOf(
        PolymarketPricePoint(NOW - 120_000, "0.4".toBigDecimal()),
        PolymarketPricePoint(NOW - 60_000, "0.5".toBigDecimal()),
    )

    @Test
    fun `GIVEN match with moneyline and spread WHEN resumed THEN history of moneyline alone is requested`() = runTest {
        // Arrange
        stubHistory()
        val controller = controller()
        val match = event.copy(
            gameId = "fixture-1",
            teams = createSoccerMatchTeams(),
            totalMarketsCount = 2,
            markets = listOf(
                createPolymarketMarket(
                    id = "winner",
                    sportsMarketType = "moneyline",
                    outcomes = listOf(createPolymarketOutcome("home", "Home"), createPolymarketOutcome("away", "Away")),
                ),
                createPolymarketMarket(id = "spread", sportsMarketType = "spreads", orderIndex = 1),
            ),
        )

        // Act
        controller.onResume()
        controller.update(match)
        runCurrent()

        // Assert
        coVerify(exactly = 1) {
            getHistory(
                match,
                setOf(
                    PolymarketHistoryToken("winner", "home", PolymarketMarketVersion.V1),
                    PolymarketHistoryToken("winner", "away", PolymarketMarketVersion.V1),
                ),
                any(),
            )
        }
        assertThat(controller.chart().series.map { it.title }).containsExactly("Home", "Away").inOrder()
    }

    @Test
    fun `GIVEN paused screen WHEN initial event arrives THEN history starts only on resume`() = runTest {
        // Arrange
        stubHistory()
        val controller = controller()

        // Act
        controller.update(event)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { getHistory(any(), any(), any()) }
        controller.onResume()
        runCurrent()
        coVerify(exactly = 1) { getHistory(event, any(), any()) }
        assertThat(controller.chart().series.single().points.map { it.probability }).containsExactly(0.4, 0.5).inOrder()
    }

    @Test
    fun `GIVEN known lifetime WHEN loading Max THEN request uses domain range and fidelity`() = runTest {
        // Arrange
        stubHistory()
        val controller = controller()

        // Act
        controller.onResume()
        controller.update(event)
        runCurrent()

        // Assert
        coVerify(exactly = 1) {
            getHistory(
                event,
                setOf(PolymarketHistoryToken("market-1", "asset-1", PolymarketMarketVersion.V1)),
                PolymarketPriceHistoryQuery(
                    PolymarketPriceHistoryQuery.Window.Range(Instant.parse(event.startDate)),
                    fidelityMinutes = 60,
                ),
            )
        }
    }

    @Test
    fun `GIVEN slow hour request WHEN changing to day THEN old request is cancelled`() = runTest {
        // Arrange
        stubHistory()
        val controller = loadedController()
        val pending = CompletableDeferred<Unit>()
        var cancelled = false
        coEvery { getHistory(any(), any(), match { it.window == hourWindow }) } coAnswers {
            try {
                pending.await()
                emptyMap()
            } finally {
                cancelled = true
            }
        }
        controller.selectPeriod("1h")
        runCurrent()

        // Act
        controller.selectPeriod("1d")
        runCurrent()

        // Assert
        assertThat(cancelled).isTrue()
        assertThat(controller.state.value?.selectedPeriod).isEqualTo(PolymarketChartPeriod.Day)
        assertThat(controller.state.value?.request).isNull()
    }

    @Test
    fun `GIVEN pending history WHEN paused THEN request is cancelled and resume reloads retained period`() = runTest {
        // Arrange
        stubHistory()
        val controller = loadedController()
        var cancelled = false
        coEvery { getHistory(any(), any(), match { it.window == hourWindow }) } coAnswers {
            try {
                CompletableDeferred<Unit>().await()
                emptyMap()
            } finally {
                cancelled = true
            }
        }
        controller.selectPeriod("1h")
        runCurrent()

        // Act
        controller.onPause()
        runCurrent()

        // Assert
        assertThat(cancelled).isTrue()
        assertThat(controller.state.value?.selectedPeriod).isEqualTo(PolymarketChartPeriod.Max)
        assertThat(controller.state.value?.request).isNull()
        controller.onResume()
        runCurrent()
        coVerify(exactly = 2) { getHistory(event, any(), match { it.window is PolymarketPriceHistoryQuery.Window.Range }) }
    }

    @Test
    fun `GIVEN cancelled request ignores cancellation WHEN another event loads THEN old result cannot replace it`() = runTest {
        // Arrange
        val pending = CompletableDeferred<Unit>()
        coEvery { getHistory(event, any(), any()) } coAnswers {
            withContext(NonCancellable) { pending.await() }
            secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
        }
        val another = createPolymarketEvent(id = "another")
        coEvery { getHistory(another, any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { emptyList<PolymarketPricePoint>().right() }
        }
        val controller = controller()
        controller.onResume()
        controller.update(event)
        runCurrent()

        // Act
        controller.update(another)
        runCurrent()
        pending.complete(Unit)
        runCurrent()

        // Assert
        assertThat(controller.state.value?.content?.eventId).isEqualTo("another")
        assertThat(controller.state.value?.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
    }

    @Test
    fun `GIVEN period request fails WHEN complete THEN previous chart and period remain`() = runTest {
        // Arrange
        stubHistory()
        val controller = loadedController()
        val before = controller.state.value
        coEvery { getHistory(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { PolymarketPriceHistoryError.Network.left() }
        }

        // Act
        controller.selectPeriod("1h")
        runCurrent()

        // Assert
        assertThat(controller.state.value).isEqualTo(before?.copy(hasFailure = true))
    }

    @Test
    fun `GIVEN initial history failure WHEN next event refresh succeeds THEN history is retried`() = runTest {
        // Arrange
        coEvery { getHistory(any(), any(), any()) } returns emptyMap()
        val controller = loadedController()
        assertThat(controller.state.value?.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
        stubHistory()

        // Act
        controller.update(event)
        runCurrent()

        // Assert
        assertThat(controller.chart().series.single().points).hasSize(2)
        coVerify(exactly = 2) { getHistory(event, any(), any()) }
    }

    @Test
    fun `GIVEN one failed market history WHEN loaded THEN valid row remains without invented points`() = runTest {
        // Arrange
        val grouped = event.copy(markets = event.markets + createPolymarketMarket(
            id = "other-market",
            outcomes = listOf(createPolymarketOutcome(assetId = "other-asset")),
        ))
        coEvery { getHistory(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith {
                if (it.assetId == "asset-1") history.right() else PolymarketPriceHistoryError.Network.left()
            }
        }
        val controller = controller()

        // Act
        controller.onResume()
        controller.update(grouped)
        runCurrent()

        // Assert
        assertThat(controller.chart().series.map { it.points.size }).containsExactly(2, 0).inOrder()
        assertThat(controller.state.value?.hasFailure).isTrue()
    }

    @Test
    fun `GIVEN empty history WHEN loaded THEN shows No data without failure`() = runTest {
        // Arrange
        coEvery { getHistory(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { emptyList<PolymarketPricePoint>().right() }
        }

        // Act
        val controller = loadedController()

        // Assert
        assertThat(controller.state.value?.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
        assertThat(controller.state.value?.hasFailure).isFalse()
    }

    @Test
    fun `GIVEN live quotes WHEN backend timestamp repeats THEN no later point is invented`() = runTest {
        // Arrange
        stubHistory()
        val live = event.copy(isLive = true, markets = listOf(createPolymarketMarket(
            outcomes = listOf(createPolymarketOutcome(probability = "0.7".toBigDecimal())),
        )))
        val controller = controller()
        controller.onResume()
        controller.update(live)
        runCurrent()
        advanceTimeBy(10_000)
        val snapshot = live.copy(dataFetchedAt = Instant.ofEpochMilli(NOW + 5_000))
        controller.update(snapshot)
        val fresh = controller.chart().series.single().points

        // Act
        advanceTimeBy(10_000)
        controller.update(snapshot)
        controller.onRefreshFailed()
        runCurrent()

        // Assert
        assertThat(fresh.last().timestampMillis).isEqualTo(NOW + 5_000)
        assertThat(controller.chart().series.single().points).isEqualTo(fresh)
        coVerify(exactly = 1) { getHistory(any(), any(), any()) }
    }

    @Test
    fun `GIVEN live history WHEN refresh gap exceeds fidelity THEN history is reloaded`() = runTest {
        // Arrange
        stubHistory()
        val controller = controller()
        val live = event.copy(isLive = true)
        controller.onResume()
        controller.update(live)
        runCurrent()

        // Act
        advanceTimeBy(60_000)
        controller.update(live)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { getHistory(live, any(), any()) }
    }

    @Test
    fun `GIVEN active event WHEN it closes THEN Max is loaded and live stops`() = runTest {
        // Arrange
        stubHistory()
        val controller = controller()
        controller.onResume()
        controller.update(event.copy(isLive = true))
        runCurrent()

        // Act
        controller.update(event.copy(status = PolymarketStatus.CLOSED, isLive = true))
        runCurrent()

        // Assert
        assertThat(controller.state.value?.content?.periods).containsExactly(PolymarketChartPeriod.Max)
        assertThat(controller.state.value?.selectedPeriod).isEqualTo(PolymarketChartPeriod.Max)
        assertThat(controller.chart().latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Hidden)
    }

    @Test
    fun `GIVEN live event WHEN WS quote arrives with wide spread THEN chart tail uses midpoint without trade fallback`() =
        runTest {
            // Arrange
            stubHistory()
            val live = event.copy(
                isLive = true,
                dataFetchedAt = Instant.ofEpochMilli(NOW),
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.50".toBigDecimal())),
                    ),
                ),
            )
            val controller = controller()
            controller.onResume()
            controller.update(live)
            runCurrent()

            // Act
            advanceTimeBy(5_000)
            controller.update(
                event = live,
                quotes = mapOf(
                    "asset-1" to quote(
                        assetId = "asset-1",
                        bid = "0.20",
                        ask = "0.80",
                        lastTrade = "0.95",
                        updatedAt = NOW + 5_000,
                    ),
                ),
                isRestUpdate = false,
            )
            advanceTimeBy(5_000)
            // Crossed book (bid > ask) must not update the tail even with a newer timestamp and trade price.
            controller.update(
                event = live,
                quotes = mapOf(
                    "asset-1" to quote(
                        assetId = "asset-1",
                        bid = "0.85",
                        ask = "0.75",
                        lastTrade = "0.99",
                        updatedAt = NOW + 10_000,
                    ),
                ),
                isRestUpdate = false,
            )
            runCurrent()

            // Assert
            val points = controller.chart().series.single().points
            assertThat(points.last()).isEqualTo(PolymarketProbabilityChart.Point(NOW + 5_000, 0.5))
        }

    @Test
    fun `GIVEN live event without dataFetchedAt WHEN WS tick arrives for one series THEN only that series advances`() =
        runTest {
            // Arrange
            stubHistory()
            val live = event.copy(
                isLive = true,
                dataFetchedAt = null,
                totalMarketsCount = 1,
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(
                            createPolymarketOutcome(assetId = "a1", title = "Team A", probability = "0.55".toBigDecimal()),
                            createPolymarketOutcome(assetId = "a2", title = "Team B", probability = "0.45".toBigDecimal()),
                        ),
                    ),
                ),
            )
            val controller = controller()
            controller.onResume()
            controller.update(live)
            runCurrent()

            // Act
            advanceTimeBy(5_000)
            controller.update(
                event = live,
                quotes = mapOf("a1" to quote(assetId = "a1", bid = "0.60", ask = "0.64", updatedAt = NOW + 5_000)),
                isRestUpdate = false,
            )
            advanceTimeBy(5_000)
            controller.update(
                event = live,
                quotes = mapOf("a1" to quote(assetId = "a1", bid = "0.64", ask = "0.68", updatedAt = NOW + 10_000)),
                isRestUpdate = false,
            )
            runCurrent()

            // Assert
            val pointsA1 = controller.chart().series.first { it.title == "Team A" }.points
            val pointsA2 = controller.chart().series.first { it.title == "Team B" }.points
            assertThat(pointsA1.takeLast(2)).containsExactly(
                PolymarketProbabilityChart.Point(NOW + 5_000, 0.62),
                PolymarketProbabilityChart.Point(NOW + 10_000, 0.66),
            ).inOrder()
            assertThat(pointsA2.last()).isEqualTo(PolymarketProbabilityChart.Point(NOW, 0.45))
        }

    @Test
    fun `GIVEN live event WHEN WS drops to REST and recovers THEN timestamps stay strictly monotonic`() = runTest {
        // Arrange
        stubHistory()
        val live = event.copy(
            isLive = true,
            dataFetchedAt = Instant.ofEpochMilli(NOW),
            markets = listOf(
                createPolymarketMarket(
                    outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.50".toBigDecimal())),
                ),
            ),
        )
        val controller = controller()
        controller.onResume()
        controller.update(live)
        runCurrent()

        // Act: WS at +10s, stale REST at +8s (ignored), fresh REST at +15s, stale WS book at +12s (ignored), live WS at +20s
        advanceTimeBy(10_000)
        controller.update(
            event = live,
            quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.60", ask = "0.64", updatedAt = NOW + 10_000)),
            isRestUpdate = false,
        )
        advanceTimeBy(5_000)
        controller.update(
            event = live.copy(
                dataFetchedAt = Instant.ofEpochMilli(NOW + 8_000),
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.51".toBigDecimal())),
                    ),
                ),
            ),
            quotes = emptyMap(),
            isRestUpdate = true,
        )
        controller.update(
            event = live.copy(
                dataFetchedAt = Instant.ofEpochMilli(NOW + 15_000),
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.58".toBigDecimal())),
                    ),
                ),
            ),
            quotes = emptyMap(),
            isRestUpdate = true,
        )
        advanceTimeBy(5_000)
        controller.update(
            event = live,
            quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.54", ask = "0.56", updatedAt = NOW + 12_000)),
            isRestUpdate = false,
        )
        controller.update(
            event = live,
            quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.70", ask = "0.74", updatedAt = NOW + 20_000)),
            isRestUpdate = false,
        )
        runCurrent()

        // Assert
        val tail = controller.chart().series.single().points.drop(history.size)
        assertThat(tail).containsExactly(
            PolymarketProbabilityChart.Point(NOW + 10_000, 0.62),
            PolymarketProbabilityChart.Point(NOW + 15_000, 0.58),
            PolymarketProbabilityChart.Point(NOW + 20_000, 0.72),
        ).inOrder()
    }

    @Test
    fun `GIVEN failed history WHEN WS ticks arrive THEN history is retried only on REST update`() = runTest {
        // Arrange
        coEvery { getHistory(any(), any(), any()) } returns mapOf(
            PolymarketHistoryToken("market-1", "asset-1", PolymarketMarketVersion.V1) to
                PolymarketPriceHistoryError.Network.left(),
        )
        val live = event.copy(isLive = true, dataFetchedAt = Instant.ofEpochMilli(NOW))
        val controller = controller()
        controller.onResume()
        controller.update(live)
        runCurrent()

        // Act
        advanceTimeBy(1_000)
        controller.update(
            event = live,
            quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.60", ask = "0.64", updatedAt = NOW + 1_000)),
            isRestUpdate = false,
        )
        advanceTimeBy(1_000)
        controller.update(
            event = live,
            quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.61", ask = "0.65", updatedAt = NOW + 2_000)),
            isRestUpdate = false,
        )
        runCurrent()
        coVerify(exactly = 1) { getHistory(any(), any(), any()) }

        advanceTimeBy(8_000)
        controller.update(event = live.copy(dataFetchedAt = Instant.ofEpochMilli(NOW + 10_000)), isRestUpdate = true)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { getHistory(any(), any(), any()) }
    }

    @Test
    fun `GIVEN live event WHEN marked ended before closing THEN live quotes stop and no tail point is added`() =
        runTest {
            // Arrange
            stubHistory()
            val live = event.copy(
                isLive = true,
                dataFetchedAt = Instant.ofEpochMilli(NOW),
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.50".toBigDecimal())),
                    ),
                ),
            )
            val controller = controller()
            controller.onResume()
            controller.update(live)
            runCurrent()
            val beforeEnd = controller.chart().series.single().points

            // Act
            advanceTimeBy(5_000)
            controller.update(
                event = live.copy(isEnded = true, dataFetchedAt = Instant.ofEpochMilli(NOW + 5_000)),
                quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.90", ask = "0.94", updatedAt = NOW + 5_000)),
                isRestUpdate = true,
            )
            runCurrent()

            // Assert
            assertThat(controller.state.value?.content?.isLive).isFalse()
            assertThat(controller.chart().series.single().points).isEqualTo(beforeEnd)
            assertThat(controller.chart().latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Still)
        }

    @Test
    fun `GIVEN multi market live event WHEN WS quote flips probabilities THEN selected series stay stable`() = runTest {
        // Arrange
        stubHistory()
        val markets = (1..5).map { index ->
            createPolymarketMarket(
                id = "m$index",
                groupItemTitle = "Runner $index",
                orderIndex = index,
                outcomes = listOf(
                    createPolymarketOutcome(
                        assetId = "a$index",
                        title = "Yes",
                        probability = "0.${6 - index}0".toBigDecimal(),
                    ),
                    createPolymarketOutcome(assetId = "no$index", title = "No"),
                ),
            )
        }
        val multi = event.copy(isLive = true, totalMarketsCount = 5, markets = markets)
        val controller = controller()
        controller.onResume()
        // Act
        controller.update(
            event = multi,
            quotes = mapOf("a5" to quote(assetId = "a5", bid = "0.90", ask = "0.94", updatedAt = NOW)),
            isRestUpdate = true,
        )
        runCurrent()
        advanceTimeBy(5_000)
        controller.update(
            event = multi,
            quotes = mapOf(
                "a5" to quote(assetId = "a5", bid = "0.95", ask = "0.97", updatedAt = NOW + 5_000),
                "a1" to quote(assetId = "a1", bid = "0.05", ask = "0.07", updatedAt = NOW + 5_000),
            ),
            isRestUpdate = false,
        )
        runCurrent()

        // Assert
        assertThat(controller.chart().series.map { it.title })
            .containsExactly("Runner 1", "Runner 2", "Runner 3", "Runner 4")
            .inOrder()
        coVerify(exactly = 1) { getHistory(any(), any(), any()) }
    }

    @Test
    fun `GIVEN loaded chart whose periodic reload fails WHEN WS ticks arrive THEN history is retried only on REST update`() =
        runTest {
            // Arrange
            stubHistory()
            val live = event.copy(
                isLive = true,
                dataFetchedAt = Instant.ofEpochMilli(NOW),
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(assetId = "asset-1", probability = "0.50".toBigDecimal())),
                    ),
                ),
            )
            val controller = controller()
            controller.onResume()
            controller.update(live)
            runCurrent()
            controller.selectPeriod(PolymarketChartPeriod.SixHours.id)
            runCurrent()
            coEvery { getHistory(any(), any(), any()) } returns mapOf(
                PolymarketHistoryToken("market-1", "asset-1", PolymarketMarketVersion.V1) to
                    PolymarketPriceHistoryError.Network.left(),
            )
            advanceTimeBy(300_000)
            controller.update(
                event = live,
                quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.60", ask = "0.64", updatedAt = NOW + 300_000)),
                isRestUpdate = false,
            )
            runCurrent()
            coVerify(exactly = 3) { getHistory(any(), any(), any()) }

            // Act
            repeat(5) { step ->
                advanceTimeBy(300)
                val ts = NOW + 300_000 + (step + 1) * 300L
                controller.update(
                    event = live,
                    quotes = mapOf("asset-1" to quote(assetId = "asset-1", bid = "0.61", ask = "0.65", updatedAt = ts)),
                    isRestUpdate = false,
                )
                runCurrent()
            }
            coVerify(exactly = 3) { getHistory(any(), any(), any()) }

            advanceTimeBy(8_500)
            controller.update(
                event = live.copy(dataFetchedAt = Instant.ofEpochMilli(NOW + 310_000)),
                isRestUpdate = true,
            )
            runCurrent()

            // Assert
            coVerify(exactly = 4) { getHistory(any(), any(), any()) }
        }

    private fun quote(
        assetId: String,
        bid: String,
        ask: String,
        updatedAt: Long,
        lastTrade: String? = null,
        status: PolymarketLiveQuote.Status = PolymarketLiveQuote.Status.LIVE,
    ) = PolymarketLiveQuote(
        assetId = assetId,
        bestBid = bid.toBigDecimal(),
        bestAsk = ask.toBigDecimal(),
        lastTradePrice = lastTrade?.toBigDecimal(),
        updatedAtMillis = updatedAt,
        status = status,
    )

    private fun stubHistory() {
        coEvery { getHistory(any(), any(), any()) } coAnswers {
            secondArg<Set<PolymarketHistoryToken>>().associateWith { history.right() }
        }
    }

    private fun TestScope.controller() = PolymarketEventChartController(
        scope = backgroundScope,
        getHistory = getHistory,
        currentTimeProvider = { NOW + testScheduler.currentTime },
    )

    private fun TestScope.loadedController(): PolymarketEventChartController = controller().also {
        it.onResume()
        it.update(event)
        runCurrent()
    }

    private fun PolymarketEventChartController.chart() = state.value!!.chart as PolymarketProbabilityChart.State.Content

    private companion object {
        const val NOW = 1_790_000_000_000L
        const val TEN_DAYS = 864_000_000L
        val hourWindow = PolymarketPriceHistoryQuery.Window.Interval(PolymarketPriceInterval.HOUR)
    }
}