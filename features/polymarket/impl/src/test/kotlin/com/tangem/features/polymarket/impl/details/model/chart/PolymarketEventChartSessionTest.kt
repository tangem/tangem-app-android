package com.tangem.features.polymarket.impl.details.model.chart

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart
import com.tangem.features.polymarket.impl.common.ui.chart.PolymarketProbabilityChart.Point
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import java.time.Duration
import java.time.Instant
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes

internal class PolymarketEventChartSessionTest {
    private val content = PolymarketChartContent.create(createPolymarketEvent(), NOW)
    private val key = content.outcomes.single().key
    private val history = PolymarketChartHistory(
        persistentMapOf(key to persistentListOf(Point(NOW - 120_000, 0.4), Point(NOW - 60_000, 0.5))),
        1.minutes,
    )

    @Test
    fun `GIVEN loaded Max WHEN new period fails THEN previous graph and selected period are restored`() {
        // Arrange
        val session = loaded()
        val before = session.state.value

        // Act
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)
        val loading = session.state.value
        session.apply(loading.request!!, null, NOW)

        // Assert
        assertThat(session.state.value).isEqualTo(before.copy(hasFailure = true))
    }

    @Test
    fun `GIVEN loaded Max WHEN an unloaded period is selected THEN the previous graph stays as loading content`() {
        // Arrange
        val session = loaded()
        val before = session.state.value.chart as PolymarketProbabilityChart.State.Content

        // Act
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)

        // Assert
        assertThat(session.state.value.chart).isEqualTo(before.copy(isLoading = true))
        assertThat(session.state.value.selectedPeriod).isEqualTo(PolymarketChartPeriod.Hour)
        assertThat(session.state.value.displayedPeriod).isEqualTo(PolymarketChartPeriod.Max)
    }

    @Test
    fun `GIVEN a period without data WHEN an unloaded period is selected THEN the skeleton is shown`() {
        // Arrange
        val session = PolymarketEventChartSession(content).apply {
            reload(NOW)
            apply(state.value.request!!, history.copy(points = persistentMapOf(key to persistentListOf())), NOW)
        }

        // Act
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)

        // Assert
        assertThat(session.state.value.chart).isEqualTo(PolymarketProbabilityChart.State.Loading)
    }

    @Test
    fun `GIVEN live event showing Max WHEN Live is selected for the first time THEN the Max graph stays still`() {
        // Arrange
        val live = PolymarketChartContent.create(createPolymarketEvent(isLive = true), NOW)
        val session = PolymarketEventChartSession(live)
        session.selectPeriod(PolymarketChartPeriod.Max, NOW)
        session.apply(session.state.value.request!!, history, NOW)
        val max = session.state.value.chart as PolymarketProbabilityChart.State.Content

        // Act
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)

        // Assert
        assertThat(max.latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Still)
        assertThat(session.state.value.chart).isEqualTo(max.copy(isLoading = true))
    }

    @Test
    fun `GIVEN hour requested twice around another period WHEN first hour finishes THEN only newest request can apply`() {
        // Arrange
        val session = loaded()
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)
        val first = session.state.value.request!!
        session.selectPeriod(PolymarketChartPeriod.Day, NOW)
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)
        val latest = session.state.value
        val hourPoints = persistentListOf(Point(NOW - 90_000, 0.6), Point(NOW - 30_000, 0.7))
        val hourHistory = history.copy(points = persistentMapOf(key to hourPoints))

        // Act
        session.apply(first, hourHistory, NOW)

        // Assert
        assertThat(session.state.value).isEqualTo(latest)
        session.apply(latest.request!!, hourHistory, NOW)
        val chart = session.state.value.chart as PolymarketProbabilityChart.State.Content
        assertThat(session.state.value.selectedPeriod).isEqualTo(PolymarketChartPeriod.Hour)
        assertThat(session.state.value.request).isNull()
        assertThat(chart.isLoading).isFalse()
        assertThat(chart.series.single().points).containsExactlyElementsIn(hourPoints).inOrder()
    }

    @Test
    fun `GIVEN cached Max WHEN returning from hour THEN cached data appears during refresh`() {
        // Arrange
        val session = loaded()
        val original = session.state.value.chart
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)
        session.apply(session.state.value.request!!, history, NOW)

        // Act
        session.selectPeriod(PolymarketChartPeriod.Max, NOW)

        // Assert
        assertThat(session.state.value.chart).isEqualTo(original)
        assertThat(session.state.value.request?.period).isEqualTo(PolymarketChartPeriod.Max)
    }

    @Test
    fun `GIVEN pending history WHEN owner pauses THEN late result cannot replace retained chart`() {
        // Arrange
        val session = loaded()
        val before = session.state.value
        session.selectPeriod(PolymarketChartPeriod.Hour, NOW)
        val request = session.state.value.request!!

        // Act
        session.cancelLoading(NOW)
        session.apply(request, history, NOW)

        // Assert
        assertThat(session.state.value).isEqualTo(before)
    }

    @Test
    fun `GIVEN another event with same token WHEN old response arrives THEN old history stays isolated`() {
        // Arrange
        val session = loaded()
        session.reload(NOW)
        val oldRequest = session.state.value.request!!
        val another = PolymarketChartContent.create(
            createPolymarketEvent(id = "another", markets = listOf(createPolymarketMarket(eventId = "another"))), NOW,
        )

        // Act
        session.refresh(another, NOW)
        val waiting = session.state.value
        session.apply(oldRequest, history, NOW)

        // Assert
        assertThat(session.state.value).isEqualTo(waiting)
        assertThat(waiting.chart).isEqualTo(PolymarketProbabilityChart.State.Loading)
        assertThat(waiting.request?.eventId).isEqualTo("another")
    }

    @Test
    fun `GIVEN token under new market version WHEN refreshing THEN old cache is discarded`() {
        // Arrange
        val session = loaded()
        val updated = PolymarketChartContent.create(
            createPolymarketEvent(markets = listOf(createPolymarketMarket(version = PolymarketMarketVersion.V2))), NOW,
        )

        // Act
        session.refresh(updated, NOW)

        // Assert
        assertThat(session.state.value.chart).isEqualTo(PolymarketProbabilityChart.State.Loading)
        assertThat(session.state.value.request!!.outcomes.single().key.version).isEqualTo(PolymarketMarketVersion.V2)
    }

    @Test
    fun `GIVEN history succeeds empty WHEN applied THEN chart shows no data without a failure`() {
        // Arrange
        val session = loaded()
        session.reload(NOW)

        // Act
        session.apply(session.state.value.request!!, history.copy(points = persistentMapOf(key to persistentListOf())), NOW)

        // Assert
        assertThat(session.state.value.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
        assertThat(session.state.value.hasFailure).isFalse()
    }

    @Test
    fun `GIVEN independent rows and partial failure WHEN applied THEN missing row has no invented points`() {
        // Arrange
        val event = createPolymarketEvent(markets = listOf(
            createPolymarketMarket(id = "a", outcomes = listOf(createPolymarketOutcome(assetId = "a"))),
            createPolymarketMarket(id = "b", outcomes = listOf(createPolymarketOutcome(assetId = "b"))),
        ))
        val selected = PolymarketChartContent.create(event, NOW)
        val session = PolymarketEventChartSession(selected)
        session.reload(NOW)
        val partial = history.copy(points = persistentMapOf(selected.outcomes.first().key to history.points.getValue(key)))

        // Act
        session.apply(session.state.value.request!!, partial, NOW)

        // Assert
        val chart = session.state.value.chart as PolymarketProbabilityChart.State.Content
        assertThat(chart.series.first().points).isEqualTo(history.points.getValue(key))
        assertThat(chart.series.last().points).isEmpty()
        assertThat(session.state.value.hasFailure).isTrue()
    }

    @Test
    fun `GIVEN confirmed binary pair WHEN one history is missing THEN it mirrors only that same market`() {
        // Arrange
        val market = createPolymarketMarket(outcomes = listOf(
            createPolymarketOutcome("yes", "Yes"), createPolymarketOutcome("no", "No"),
        ))
        val selected = PolymarketChartContent.create(createPolymarketEvent(markets = listOf(market)), NOW)
        val partial = history.copy(points = persistentMapOf(
            selected.outcomes.first().key to persistentListOf(Point(NOW - 120_000, 0.25), Point(NOW - 60_000, 0.5)),
        ))

        // Act
        val series = selected.series(partial)

        // Assert
        assertThat(series.last().points).containsExactly(Point(NOW - 120_000, 0.75), Point(NOW - 60_000, 0.5)).inOrder()
    }

    @Test
    fun `GIVEN live event WHEN polls arrive then a gap occurs THEN tail grows and stale history is requested`() {
        // Arrange
        val event = createPolymarketEvent(isLive = true, markets = listOf(createPolymarketMarket(
            outcomes = listOf(createPolymarketOutcome(probability = "0.6".toBigDecimal())),
        )))
        val live = PolymarketChartContent.create(event, NOW)
        val session = PolymarketEventChartSession(live)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)

        // Act
        session.refresh(live, NOW + 10_000)
        val flowing = session.state.value
        session.refresh(live, NOW + 80_000)

        // Assert
        val chart = flowing.chart as PolymarketProbabilityChart.State.Content
        assertThat(chart.series.single().points.last()).isEqualTo(Point(NOW + 10_000, 0.6))
        assertThat(chart.latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Pulsing)
        assertThat(flowing.request).isNull()
        assertThat(session.state.value.request?.period).isEqualTo(PolymarketChartPeriod.Hour)
    }

    @Test
    fun `GIVEN closed event while Live is shown WHEN Max loading fails THEN unavailable Live is not restored`() {
        // Arrange
        val live = PolymarketChartContent.create(createPolymarketEvent(isLive = true), NOW)
        val session = PolymarketEventChartSession(live)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)
        val closed = PolymarketChartContent.create(createPolymarketEvent(status = PolymarketStatus.CLOSED), NOW)

        // Act
        session.refresh(closed, NOW)
        session.apply(session.state.value.request!!, null, NOW)

        // Assert
        assertThat(session.state.value.selectedPeriod).isEqualTo(PolymarketChartPeriod.Max)
        assertThat(session.state.value.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
        assertThat(session.state.value.hasFailure).isTrue()
    }

    @Test
    fun `GIVEN a failed live refresh after a long gap WHEN another event update arrives THEN old chart is retained`() {
        // Arrange
        val live = PolymarketChartContent.create(createPolymarketEvent(isLive = true), NOW)
        val session = PolymarketEventChartSession(live)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)
        val original = (session.state.value.chart as PolymarketProbabilityChart.State.Content).series

        // Act
        session.refresh(live, NOW + 7_200_000)
        session.apply(session.state.value.request!!, null, NOW + 7_200_000)

        // Assert
        val chart = session.state.value.chart as PolymarketProbabilityChart.State.Content
        assertThat(chart.series).isEqualTo(original)
        assertThat(chart.latestMarker).isEqualTo(PolymarketProbabilityChart.LatestMarker.Hidden)
        assertThat(session.state.value.hasFailure).isTrue()
    }

    @Test
    fun `GIVEN missing live quotes WHEN polls continue THEN previous points survive and history still becomes stale`() {
        // Arrange
        val event = createPolymarketEvent(isLive = true, markets = listOf(createPolymarketMarket(
            outcomes = listOf(createPolymarketOutcome(probability = "0.6".toBigDecimal())),
        )))
        val live = PolymarketChartContent.create(event, NOW)
        val session = PolymarketEventChartSession(live)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)
        session.refresh(live, NOW + 10_000)
        val before = session.state.value.chart
        val missing = PolymarketChartContent.create(createPolymarketEvent(isLive = true), NOW, previous = live)

        // Act
        session.refresh(missing, NOW + 20_000)
        val withMissingQuote = session.state.value.chart
        session.refresh(missing, NOW + 70_000)

        // Assert
        assertThat(withMissingQuote).isEqualTo(before)
        assertThat(session.state.value.request?.period).isEqualTo(PolymarketChartPeriod.Hour)
    }

    @Test
    fun `GIVEN 6h shown and 1w in flight WHEN 6h ages out and 1w fails THEN 1w stays selected and 6h is not restored`() {
        // Arrange
        val marketStart = Instant.ofEpochMilli(NOW)
        val beforeThreshold = marketStart.plus(Duration.ofDays(30).minusMinutes(1)).toEpochMilli()
        val afterThreshold = marketStart.plus(Duration.ofDays(30).plusMinutes(1)).toEpochMilli()
        val event = createPolymarketEvent(
            markets = listOf(createPolymarketMarket(startDate = marketStart.toString())),
        )
        val underMonth = PolymarketChartContent.create(event, beforeThreshold)
        val overMonth = PolymarketChartContent.create(event, afterThreshold, previous = underMonth)
        val session = PolymarketEventChartSession(underMonth)
        session.selectPeriod(PolymarketChartPeriod.SixHours, beforeThreshold)
        session.apply(session.state.value.request!!, history, beforeThreshold)
        session.selectPeriod(PolymarketChartPeriod.Week, beforeThreshold)
        val weekRequest = session.state.value.request!!

        // Act
        session.refresh(overMonth, afterThreshold)
        val whileLoading = session.state.value.chart
        session.apply(weekRequest, null, afterThreshold)

        // Assert
        assertThat(whileLoading).isEqualTo(PolymarketProbabilityChart.State.Loading)
        assertThat(session.state.value.selectedPeriod).isEqualTo(PolymarketChartPeriod.Week)
        assertThat(session.state.value.chart).isEqualTo(PolymarketProbabilityChart.State.NoData)
        assertThat(session.state.value.hasFailure).isTrue()
    }

    @Test
    fun `GIVEN displayed chart whose periodic reload fails WHEN rapid refreshes arrive THEN reload backs off for fidelity`() {
        // Arrange
        val event = createPolymarketEvent(
            isLive = true,
            markets = listOf(
                createPolymarketMarket(
                    outcomes = listOf(createPolymarketOutcome(probability = "0.6".toBigDecimal())),
                ),
            ),
        )
        val live = PolymarketChartContent.create(event, NOW)
        val session = PolymarketEventChartSession(live)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)
        session.refresh(live, NOW + 60_000, quoteTimestampsMillis = emptyMap())
        val failedRequest = session.state.value.request!!
        session.apply(failedRequest, null, NOW + 60_000)

        // Act
        session.refresh(live, NOW + 60_300, quoteTimestampsMillis = emptyMap())
        val duringBackoff = session.state.value.request
        session.refresh(live, NOW + 120_000, quoteTimestampsMillis = emptyMap())

        // Assert
        assertThat(duringBackoff).isNull()
        assertThat(session.state.value.request?.period).isEqualTo(PolymarketChartPeriod.Hour)
    }

    @Test
    fun `GIVEN live hour chart WHEN multiple ticks arrive within one second THEN points coalesce per second`() {
        // Arrange
        val live1 = PolymarketChartContent.create(
            createPolymarketEvent(
                isLive = true,
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(probability = "0.60".toBigDecimal())),
                    ),
                ),
            ),
            NOW,
        )
        val live2 = PolymarketChartContent.create(
            createPolymarketEvent(
                isLive = true,
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(probability = "0.63".toBigDecimal())),
                    ),
                ),
            ),
            NOW,
            previous = live1,
        )
        val live3 = PolymarketChartContent.create(
            createPolymarketEvent(
                isLive = true,
                markets = listOf(
                    createPolymarketMarket(
                        outcomes = listOf(createPolymarketOutcome(probability = "0.67".toBigDecimal())),
                    ),
                ),
            ),
            NOW,
            previous = live2,
        )
        val session = PolymarketEventChartSession(live1)
        session.reload(NOW)
        session.apply(session.state.value.request!!, history, NOW)

        // Act
        session.refresh(live1, NOW + 1_100)
        session.refresh(live2, NOW + 1_700)
        session.refresh(live3, NOW + 2_200)

        // Assert
        val chart = session.state.value.chart as PolymarketProbabilityChart.State.Content
        assertThat(chart.series.single().points.drop(2)).containsExactly(
            Point(NOW + 1_700, 0.63),
            Point(NOW + 2_200, 0.67),
        ).inOrder()
    }

    private fun loaded(): PolymarketEventChartSession = PolymarketEventChartSession(content).apply {
        reload(NOW)
        apply(state.value.request!!, history, NOW)
    }

    private companion object {
        const val NOW = 1_793_613_600_000L
    }
}