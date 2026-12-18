package com.tangem.features.earn.vault.impl.apy

import arrow.core.Either
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultApyHistory
import com.tangem.domain.earn.vault.models.EarnVaultApyPeriod
import com.tangem.domain.earn.vault.models.EarnVaultApyPoint
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.vault.impl.rate.beforeFee
import com.tangem.utils.logging.TangemLogger
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import java.math.BigDecimal
import java.math.MathContext
import javax.inject.Inject

internal class VaultApyHistoryLoader @Inject constructor(
    private val repository: EarnVaultRepository,
) {

    /** @param timeZone the chart reads points in this zone, so a day is placed at its local midnight */
    suspend fun load(
        marketId: EarnVaultMarketId,
        period: EarnPeriod,
        performanceFee: BigDecimal,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
    ): Either<Throwable, EarnApyHistory> {
        val chartPeriod = VaultChartPeriod.of(period)
        return repository.getApyHistory(marketId, chartPeriod.period)
            .map { history -> history.toEarnHistory(chartPeriod, performanceFee, timeZone) }
            .mapLeft { IllegalStateException("Earn vault APY history: $it") }
    }

    /**
     * The average is taken over the vault's own days rather than the backend's: that one is after fee and counts
     * negative days differently, so its line would not sit among the bars it labels. Empty bars are not averaged.
     */
    private fun EarnVaultApyHistory.toEarnHistory(
        period: VaultChartPeriod,
        performanceFee: BigDecimal,
        timeZone: TimeZone,
    ): EarnApyHistory {
        val days = points.sortedBy(EarnVaultApyPoint::date)
            .map { point -> DatedApy(date = point.date, apy = beforeFee(point.apy, performanceFee)) }
        if (days.isEmpty()) return EarnApyHistory(points = emptyList(), average = null)

        val emptyBars = emptyBars(days, period)
        val shown = (emptyBars + dataBars(days, period)).map { bar ->
            EarnApyPoint(
                at = bar.date.atStartOfDayIn(timeZone),
                rate = EarnProductRate(fraction = bar.apy, type = EarnRateType.APY),
            )
        }
        return EarnApyHistory(points = shown, average = days.mean(), emptyStartPoints = emptyBars.size)
    }

    private fun dataBars(days: List<DatedApy>, period: VaultChartPeriod): List<DatedApy> {
        val newest = days.last().date
        return days.groupBy { day -> period.barIndex(day.date, newest) }
            .values
            .map { bar -> DatedApy(date = bar.first().date, apy = bar.mean()) }
    }

    /**
     * The backend sends days only from the vault's first one, so a young vault would stretch its few bars over the
     * whole chart. A bar missing inside the history stays missing.
     */
    private fun emptyBars(days: List<DatedApy>, period: VaultChartPeriod): List<DatedApy> {
        val newest = days.last().date
        val periodDays = newest.minus(DatePeriod(months = period.months)).daysUntil(newest)
        val periodBars = (periodDays + period.barDays - 1) / period.barDays

        return (periodBars - 1 downTo period.barIndex(days.first().date, newest) + 1).map { index ->
            DatedApy(date = newest.minus((index + 1) * period.barDays - 1, DateTimeUnit.DAY), apy = BigDecimal.ZERO)
        }
    }

    private fun List<DatedApy>.mean(): BigDecimal =
        sumOf(DatedApy::apy).divide(BigDecimal(size), MathContext.DECIMAL128)

    private data class DatedApy(val date: LocalDate, val apy: BigDecimal)
}

/** @property months the period length shown on its chip */
private enum class VaultChartPeriod(val id: String, val months: Int, val barDays: Int, val period: EarnVaultApyPeriod) {
    Month(id = "1M", months = 1, barDays = 1, period = EarnVaultApyPeriod.ONE_MONTH),
    ThreeMonths(id = "3M", months = 3, barDays = 3, period = EarnVaultApyPeriod.THREE_MONTHS),
    SixMonths(id = "6M", months = 6, barDays = 6, period = EarnVaultApyPeriod.SIX_MONTHS),
    ;

    /** Bars are counted back from the newest day, so the newest bar is always whole */
    fun barIndex(date: LocalDate, newest: LocalDate): Int = date.daysUntil(newest) / barDays

    companion object {
        fun of(period: EarnPeriod): VaultChartPeriod = entries.firstOrNull { it.id == period.id } ?: run {
            TangemLogger.e("Earn vault APY history: unknown period ${period.id}, the month is shown instead")
            Month
        }
    }
}

internal object VaultApyPeriods {
    val All: List<EarnPeriod> = VaultChartPeriod.entries.map { period ->
        EarnPeriod(
            id = period.id,
            label = resourceReference(R.string.earn_calculator_axis_months, wrappedList(period.months)),
        )
    }
}