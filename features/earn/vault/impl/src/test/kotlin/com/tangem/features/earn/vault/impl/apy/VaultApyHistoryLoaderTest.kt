package com.tangem.features.earn.vault.impl.apy

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultApyPoint
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.vault.impl.supplier.FakeEarnVaultRepository
import com.tangem.test.core.ProvideTestModels
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultApyHistoryLoaderTest {

    private val marketId = EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum")
    private var repository = FakeEarnVaultRepository()

    @BeforeEach
    fun setUp() {
        repository = FakeEarnVaultRepository().apply { apyHistory = history().right() }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN period id WHEN load THEN repository asked for its period`(model: PeriodModel) = runTest {
        // Act
        VaultApyHistoryLoader(repository).load(
            marketId = marketId,
            period = EarnPeriod(id = model.id, label = stringReference(model.id)),
            performanceFee = BigDecimal.ZERO,
        )

        // Assert
        assertThat(repository.apyHistoryRequests).containsExactly(marketId to model.expected)
    }

    @Test
    fun `GIVEN zone west of UTC WHEN load THEN points at local midnight of their day`() = runTest {
        // Arrange
        val zone = TimeZone.of("UTC-05:00")
        repository.apyHistory = history(points = days(LocalDate(2026, 11, 1), LocalDate(2026, 11, 1))).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO, zone)

        // Assert
        val expected = EarnApyHistory(
            points = zeroBars(first = LocalDate(2026, 10, 2), count = 30, timeZone = zone) +
                EarnApyPoint(
                    at = Instant.parse("2026-11-01T05:00:00Z"),
                    rate = EarnProductRate(fraction = BigDecimal("0.05"), type = EarnRateType.APY),
                ),
            average = BigDecimal("0.05"),
            emptyStartPoints = 30,
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN fee WHEN load THEN positive points before fee, negative as is and average of the shown points`() = runTest {
        // Arrange
        repository.apyHistory = history(
            points = listOf(
                EarnVaultApyPoint(date = LocalDate(2026, 11, 1), apy = BigDecimal("0.05")),
                EarnVaultApyPoint(date = LocalDate(2026, 11, 2), apy = BigDecimal("-0.01")),
            ),
            average = BigDecimal("0.05"),
        ).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal("0.15"), TimeZone.UTC)

        // Assert
        val expected = EarnApyHistory(
            points = zeroBars(first = LocalDate(2026, 10, 3), count = 29) + listOf(
                apyPoint(date = LocalDate(2026, 11, 1), apy = BigDecimal("0.05882352941176471")),
                apyPoint(date = LocalDate(2026, 11, 2), apy = BigDecimal("-0.01")),
            ),
            average = BigDecimal("0.024411764705882355"),
            emptyStartPoints = 29,
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN 3M WHEN load THEN days averaged in 3-day bars counted back from the newest day`() = runTest {
        // Arrange
        repository.apyHistory = history(
            points = listOf("0.01", "0.03", "0.03", "0.06", "0.09", "0.05", "0.05", "0.05").mapIndexed { index, apy ->
                EarnVaultApyPoint(date = LocalDate(2026, 12, 10).plus(index, DateTimeUnit.DAY), apy = BigDecimal(apy))
            },
        ).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, period("3M"), BigDecimal.ZERO, TimeZone.UTC)

        // Assert
        val expected = EarnApyHistory(
            points = zeroBars(first = LocalDate(2026, 9, 16), count = 28, barDays = 3) + listOf(
                apyPoint(date = LocalDate(2026, 12, 10), apy = BigDecimal("0.02")),
                apyPoint(date = LocalDate(2026, 12, 12), apy = BigDecimal("0.06")),
                apyPoint(date = LocalDate(2026, 12, 15), apy = BigDecimal("0.05")),
            ),
            average = BigDecimal("0.04625"),
            emptyStartPoints = 28,
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN day missing inside history WHEN load THEN it stays missing and 0 percent bars end at the first day`() =
        runTest {
            // Arrange
            repository.apyHistory = history(
                points = days(LocalDate(2026, 12, 15), LocalDate(2026, 12, 15)) +
                    days(LocalDate(2026, 12, 17), LocalDate(2026, 12, 17)),
            ).right()

            // Act
            val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO, TimeZone.UTC)

            // Assert
            val expected = EarnApyHistory(
                points = zeroBars(first = LocalDate(2026, 11, 18), count = 27) + listOf(
                    apyPoint(date = LocalDate(2026, 12, 15), apy = BigDecimal("0.05")),
                    apyPoint(date = LocalDate(2026, 12, 17), apy = BigDecimal("0.05")),
                ),
                average = BigDecimal("0.05"),
                emptyStartPoints = 27,
            )
            assertThat(actual.getOrNull()).isEqualTo(expected)
        }

    @Test
    fun `GIVEN history covering whole period WHEN load THEN no 0 percent bars`() = runTest {
        // Arrange
        val vaultDays = days(LocalDate(2026, 11, 1), LocalDate(2026, 12, 17))
        repository.apyHistory = history(points = vaultDays).right()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO, TimeZone.UTC)

        // Assert
        val expected = EarnApyHistory(
            points = vaultDays.map { day -> apyPoint(date = day.date, apy = day.apy) },
            average = BigDecimal("0.05"),
        )
        assertThat(actual.getOrNull()).isEqualTo(expected)
    }

    @Test
    fun `GIVEN empty history WHEN load THEN empty with null average`() = runTest {
        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO)

        // Assert
        assertThat(actual.getOrNull()).isEqualTo(EarnApyHistory(points = emptyList(), average = null))
    }

    @Test
    fun `GIVEN repository Left WHEN load THEN Left`() = runTest {
        // Arrange
        repository.apyHistory = EarnVaultError.VaultUnavailable.left()

        // Act
        val actual = VaultApyHistoryLoader(repository).load(marketId, month(), BigDecimal.ZERO)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `GIVEN loader WHEN periods read THEN 1M 3M 6M with short month labels`() {
        // Act
        val actual = VaultApyPeriods.All

        // Assert
        assertThat(actual).containsExactly(
            EarnPeriod(id = "1M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(1))),
            EarnPeriod(id = "3M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(3))),
            EarnPeriod(id = "6M", label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(6))),
        ).inOrder()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EmptyStart {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN history younger than period WHEN load THEN 0 percent bars from period start to first day`(
            model: EmptyStartModel,
        ) = runTest {
            // Arrange
            repository.apyHistory = history(points = days(LocalDate(2026, 12, 17), LocalDate(2026, 12, 17))).right()

            // Act
            val actual = VaultApyHistoryLoader(repository).load(
                marketId = marketId,
                period = period(model.periodId),
                performanceFee = BigDecimal.ZERO,
                timeZone = TimeZone.UTC,
            )

            // Assert
            val expected = EarnApyHistory(
                points = zeroBars(first = model.firstBar, count = model.bars, barDays = model.barDays) +
                    apyPoint(date = LocalDate(2026, 12, 17), apy = BigDecimal("0.05")),
                average = BigDecimal("0.05"),
                emptyStartPoints = model.bars,
            )
            assertThat(actual.getOrNull()).isEqualTo(expected)
        }

        private fun provideTestModels() = listOf(
            EmptyStartModel(periodId = "1M", barDays = 1, firstBar = LocalDate(2026, 11, 18), bars = 29),
            EmptyStartModel(periodId = "3M", barDays = 3, firstBar = LocalDate(2026, 9, 16), bars = 30),
            EmptyStartModel(periodId = "6M", barDays = 6, firstBar = LocalDate(2026, 6, 15), bars = 30),
        )
    }

    data class PeriodModel(val id: String, val expected: EarnVaultApyPeriod)

    private fun provideTestModels() = listOf(
        PeriodModel(id = "1M", expected = EarnVaultApyPeriod.ONE_MONTH),
        PeriodModel(id = "3M", expected = EarnVaultApyPeriod.THREE_MONTHS),
        PeriodModel(id = "6M", expected = EarnVaultApyPeriod.SIX_MONTHS),
        PeriodModel(id = "7D", expected = EarnVaultApyPeriod.ONE_MONTH),
    )

    data class EmptyStartModel(val periodId: String, val barDays: Int, val firstBar: LocalDate, val bars: Int)

    private fun zeroBars(first: LocalDate, count: Int, barDays: Int = 1, timeZone: TimeZone = TimeZone.UTC) =
        (0 until count).map { index ->
            apyPoint(date = first.plus(index * barDays, DateTimeUnit.DAY), apy = BigDecimal.ZERO, timeZone = timeZone)
        }

    private fun apyPoint(date: LocalDate, apy: BigDecimal, timeZone: TimeZone = TimeZone.UTC) = EarnApyPoint(
        at = date.atStartOfDayIn(timeZone),
        rate = EarnProductRate(fraction = apy, type = EarnRateType.APY),
    )

    private fun days(from: LocalDate, to: LocalDate) = generateSequence(from) { it.plus(1, DateTimeUnit.DAY) }
        .takeWhile { it <= to }
        .map { date -> EarnVaultApyPoint(date = date, apy = BigDecimal("0.05")) }
        .toList()

    private fun period(id: String) = EarnPeriod(id = id, label = stringReference(id))

    private fun month() = period("1M")

    private fun history(points: List<EarnVaultApyPoint> = emptyList(), average: BigDecimal? = null) =
        EarnVaultApyHistory(
            points = points,
            averageApy = average,
            asOf = Instant.parse("2026-11-23T10:00:00Z"),
            isStale = false,
        )
}