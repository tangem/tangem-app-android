package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.DAY
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.HOUR
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.MAX
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.MONTH
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.SIX_HOURS
import com.tangem.domain.polymarket.model.PolymarketPriceInterval.WEEK
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.time.Duration
import java.time.Instant

internal class PolymarketPriceIntervalTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Availability {
        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN market age WHEN resolving periods THEN availability follows iOS`(model: AvailabilityCase) {
            // Arrange
            val lifetime = lifetime(age = model.age)

            // Act
            val actual = PolymarketPriceInterval.available(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            AvailabilityCase(Duration.ZERO, listOf(HOUR, SIX_HOURS, MAX)),
            AvailabilityCase(Duration.ofDays(1).minusSeconds(1), listOf(HOUR, SIX_HOURS, MAX)),
            AvailabilityCase(Duration.ofDays(1), listOf(HOUR, SIX_HOURS, DAY, MAX)),
            AvailabilityCase(Duration.ofDays(7).minusSeconds(1), listOf(HOUR, SIX_HOURS, DAY, MAX)),
            AvailabilityCase(Duration.ofDays(7), listOf(HOUR, SIX_HOURS, DAY, WEEK, MAX)),
            AvailabilityCase(Duration.ofDays(30).minusSeconds(1), listOf(HOUR, SIX_HOURS, DAY, WEEK, MAX)),
            AvailabilityCase(Duration.ofDays(30), listOf(HOUR, DAY, WEEK, MONTH, MAX)),
            AvailabilityCase(null, listOf(HOUR, DAY, WEEK, MONTH, MAX)),
        )

        @Test
        fun `GIVEN closed market without dates WHEN resolving periods THEN only MAX is offered`() {
            // Arrange
            val lifetime = lifetime(age = null, status = PolymarketMarketLifetime.Status.Closed(null, null))

            // Act
            val actual = PolymarketPriceInterval.available(lifetime, NOW)

            // Assert
            assertThat(actual).containsExactly(MAX)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Grid {
        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN period and market age WHEN building query THEN grid follows iOS`(model: GridCase) {
            // Arrange
            val lifetime = lifetime(age = model.age)

            // Act
            val actual = model.interval.historyQuery(lifetime, NOW)

            // Assert
            val useOpenRange = model.interval == MAX &&
                model.age != null &&
                !model.age.isNegative &&
                model.age <= Duration.ofDays(14)
            val window = if (useOpenRange) {
                PolymarketPriceHistoryQuery.Window.Range(requireNotNull(lifetime.start))
            } else {
                PolymarketPriceHistoryQuery.Window.Interval(model.resolved)
            }
            assertThat(actual).isEqualTo(PolymarketPriceHistoryQuery(window, model.fidelity))
        }

        private fun provideTestModels() = listOf(
            GridCase(MAX, Duration.ofMinutes(-5), MAX, 720),
            GridCase(MAX, Duration.ZERO, MAX, 1),
            GridCase(MAX, Duration.ofHours(6).minusSeconds(1), MAX, 1),
            GridCase(MAX, Duration.ofHours(6), MAX, 5),
            GridCase(MAX, Duration.ofDays(1), MAX, 15),
            GridCase(MAX, Duration.ofHours(84), MAX, 30),
            GridCase(MAX, Duration.ofDays(7), MAX, 60),
            GridCase(MAX, Duration.ofDays(14), MAX, 60),
            GridCase(MAX, Duration.ofDays(14).plusSeconds(1), MAX, 60),
            GridCase(MAX, Duration.ofDays(15), MAX, 180),
            GridCase(MAX, Duration.ofDays(30), MAX, 720),
            GridCase(SIX_HOURS, Duration.ofMinutes(30), HOUR, 1),
            GridCase(DAY, Duration.ofHours(3), SIX_HOURS, 1),
            GridCase(WEEK, Duration.ofHours(12), DAY, 5),
            GridCase(MONTH, Duration.ofDays(2), WEEK, 15),
            GridCase(WEEK, Duration.ofHours(84).minusSeconds(1), WEEK, 15),
            GridCase(WEEK, Duration.ofHours(84), WEEK, 30),
            GridCase(MONTH, Duration.ofDays(15).minusSeconds(1), MONTH, 60),
            GridCase(MONTH, Duration.ofDays(15), MONTH, 180),
        ) + PolymarketPriceInterval.entries.map { GridCase(it, null, it, if (it == MAX) 720 else 10) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ClosedHistory {
        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN closed market WHEN requesting MAX THEN trading span sets grid and confirmed close bounds query`(
            model: ClosedCase,
        ) {
            // Arrange
            val lifetime = PolymarketMarketLifetime(
                START,
                PolymarketMarketLifetime.Status.Closed(model.closedAt, model.scheduledEnd),
            )

            // Act
            val actual = MAX.historyQuery(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(PolymarketPriceHistoryQuery(model.expectedWindow, model.fidelity))
        }

        private fun provideTestModels() = listOf(
            ClosedCase(
                START.plus(Duration.ofHours(3)),
                null,
                PolymarketPriceHistoryQuery.Window.Range(START, START.plus(Duration.ofHours(3))),
                5,
            ),
            ClosedCase(
                START.plus(Duration.ofDays(6)),
                NOW,
                PolymarketPriceHistoryQuery.Window.Range(START, START.plus(Duration.ofDays(6))),
                30,
            ),
            ClosedCase(
                START.plus(Duration.ofDays(14)),
                null,
                PolymarketPriceHistoryQuery.Window.Range(START, START.plus(Duration.ofDays(14))),
                60,
            ),
            ClosedCase(
                START.plus(Duration.ofDays(14)).plusSeconds(1),
                null,
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
            ClosedCase(
                START.plus(Duration.ofDays(20)),
                null,
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
            ClosedCase(
                null,
                START.plus(Duration.ofDays(2)),
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
            ClosedCase(
                null,
                NOW.plus(Duration.ofDays(30)),
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
            ClosedCase(
                null,
                null,
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
            ClosedCase(
                START.minusSeconds(1),
                null,
                PolymarketPriceHistoryQuery.Window.Interval(MAX),
                720,
            ),
        )

        @Test
        fun `GIVEN recent closed market without confirmed close WHEN requesting MAX THEN bucket sizes from full open span`() {
            // Arrange
            val recentStart = NOW.minus(Duration.ofDays(10))
            val lifetime = PolymarketMarketLifetime(
                recentStart,
                PolymarketMarketLifetime.Status.Closed(
                    closedAt = null,
                    scheduledEnd = recentStart.plus(Duration.ofHours(2)),
                ),
            )

            // Act
            val actual = MAX.historyQuery(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketPriceHistoryQuery(
                    PolymarketPriceHistoryQuery.Window.Range(recentStart, null),
                    60,
                ),
            )
        }

        @Test
        fun `GIVEN recent closed market with corrupt close before start WHEN requesting MAX THEN bucket sizes from full open span`() {
            // Arrange
            val recentStart = NOW.minus(Duration.ofDays(10))
            val lifetime = PolymarketMarketLifetime(
                recentStart,
                PolymarketMarketLifetime.Status.Closed(
                    closedAt = recentStart.minusSeconds(1),
                    scheduledEnd = null,
                ),
            )

            // Act
            val actual = MAX.historyQuery(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketPriceHistoryQuery(
                    PolymarketPriceHistoryQuery.Window.Range(recentStart, null),
                    60,
                ),
            )
        }

        @Test
        fun `GIVEN recent short closed market within retention WHEN requesting MAX THEN minute bucket is kept`() {
            // Arrange
            val recentStart = NOW.minus(Duration.ofDays(3))
            val closedAt = recentStart.plus(Duration.ofHours(3))
            val lifetime = PolymarketMarketLifetime(
                recentStart,
                PolymarketMarketLifetime.Status.Closed(closedAt = closedAt, scheduledEnd = null),
            )

            // Act
            val actual = MAX.historyQuery(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketPriceHistoryQuery(
                    PolymarketPriceHistoryQuery.Window.Range(recentStart, closedAt),
                    1,
                ),
            )
        }

        @Test
        fun `GIVEN 20-day closed market without confirmed close WHEN requesting MAX THEN interval fallback sizes from open span`() {
            // Arrange
            val start = NOW.minus(Duration.ofDays(20))
            val lifetime = PolymarketMarketLifetime(
                start,
                PolymarketMarketLifetime.Status.Closed(
                    closedAt = null,
                    scheduledEnd = start.plus(Duration.ofHours(2)),
                ),
            )

            // Act
            val actual = MAX.historyQuery(lifetime, NOW)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketPriceHistoryQuery(
                    PolymarketPriceHistoryQuery.Window.Interval(MAX),
                    180,
                ),
            )
        }
    }

    data class AvailabilityCase(val age: Duration?, val expected: List<PolymarketPriceInterval>)
    data class GridCase(
        val interval: PolymarketPriceInterval,
        val age: Duration?,
        val resolved: PolymarketPriceInterval,
        val fidelity: Int,
    )
    data class ClosedCase(
        val closedAt: Instant?,
        val scheduledEnd: Instant?,
        val expectedWindow: PolymarketPriceHistoryQuery.Window,
        val fidelity: Int,
    )

    private fun lifetime(
        age: Duration? = Duration.ofDays(60),
        status: PolymarketMarketLifetime.Status = PolymarketMarketLifetime.Status.Open,
    ) = PolymarketMarketLifetime(age?.let(NOW::minus), status)

    private companion object {
        val NOW: Instant = Instant.ofEpochSecond(1_792_668_524)
        val START: Instant = NOW.minus(Duration.ofDays(60))
    }
}