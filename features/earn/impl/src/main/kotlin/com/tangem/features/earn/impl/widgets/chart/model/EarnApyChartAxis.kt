package com.tangem.features.earn.impl.widgets.chart.model

import com.tangem.features.earn.impl.widgets.chart.ui.state.EarnApyScale
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import java.math.BigDecimal
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10

internal object EarnApyChartAxis {

    private const val GRID_INTERVALS = 3
    private const val MONTH_LABELS_COUNT = 6

    /** A month that starts this close before the next one is too narrow to hold its own name. */
    private const val MIN_LEADING_MONTH_DAYS = 15

    /** Values summed or divided from a step land a hair off a round one, so the zero grid line could print `-0%`. */
    const val VALUE_TOLERANCE = 1e-9

    private val NICE_MULTIPLIERS = listOf(1, 2, 3, 5, 10)

    /**
     * Grid lines sit on round values (`0 / 3 / 6 / 9%`) and the axis tops out at the last of them. Splitting the
     * tallest column into equal thirds instead labels lines like 3.58% as `4%`. Three intervals is all the chart
     * height holds. The axis starts at 0 unless a column is negative: then it reaches down to the first grid line
     * below the lowest one, and the step comes from the whole span, so the grid stays within four intervals.
     */
    fun scaleOf(lowestColumn: Double, tallestColumn: Double): EarnApyScale {
        val span = maxOf(tallestColumn, 0.0) - minOf(lowestColumn, 0.0)
        if (span <= 0.0) {
            return EarnApyScale(
                min = 0.0,
                max = GRID_INTERVALS.toDouble(),
                step = 1.0,
                decimals = 0,
            )
        }

        val rawStep = span / GRID_INTERVALS
        val exponent = floor(log10(rawStep)).toInt()
        val magnitude = BigDecimal.ONE.scaleByPowerOfTen(exponent)
        val step = NICE_MULTIPLIERS
            .map { multiplier -> magnitude.multiply(multiplier.toBigDecimal()) }
            .first { candidate -> candidate.toDouble() >= rawStep * (1 - VALUE_TOLERANCE) }
            .stripTrailingZeros()

        val max = when {
            lowestColumn >= 0.0 -> step.multiply(GRID_INTERVALS.toBigDecimal())
            tallestColumn <= 0.0 -> BigDecimal.ZERO
            else -> step.multiply(stepsAbove(value = tallestColumn, step = step))
        }
        val min = if (lowestColumn >= 0.0) {
            BigDecimal.ZERO
        } else {
            step.multiply(stepsAbove(value = -lowestColumn, step = step)).negate()
        }

        return EarnApyScale(
            min = min.toDouble(),
            max = max.toDouble(),
            step = step.toDouble(),
            decimals = step.scale().coerceAtLeast(0),
        )
    }

    private fun stepsAbove(value: Double, step: BigDecimal): BigDecimal =
        BigDecimal.valueOf(ceil(value / step.toDouble() - VALUE_TOLERANCE).coerceAtLeast(1.0))

    /**
     * Every month the columns reach into counts, the one the last column runs into included, but only the latest
     * twelve: a year window opens and closes in the same month, and one name must not stand at both ends. At most
     * [MONTH_LABELS_COUNT], thinned from the newest month so the current one is always named. A month the first
     * column opens in the middle of is named only when it has room and nothing is thinned, or when it is the only
     * month on the chart.
     *
     * @param columnStarts first day of every column, oldest first
     * @return the month names, oldest first
     */
    fun monthLabels(columnStarts: List<LocalDate>, locale: Locale): List<String> {
        if (columnStarts.isEmpty()) return emptyList()

        val first = columnStarts.first()
        val end = columnStarts.last().plus(columnDays(column = columnStarts.lastIndex, columnStarts), DateTimeUnit.DAY)
        val months = generateSequence(LocalDate(first.year, first.month, 1)) { it.plus(1, DateTimeUnit.MONTH) }
            .takeWhile { monthStart -> monthStart < end }
            .toList()
            .let { all -> all.filter { monthStart -> monthStart > all.last().minus(1, DateTimeUnit.YEAR) } }
            .let { all ->
                val shouldNameLeading = all.size == 1 ||
                    all.size <= MONTH_LABELS_COUNT &&
                    first.daysUntil(nextMonth(all.first())) >= MIN_LEADING_MONTH_DAYS
                all.filter { monthStart -> monthStart >= first || shouldNameLeading }
            }

        val step = ((months.size + MONTH_LABELS_COUNT - 1) / MONTH_LABELS_COUNT).coerceAtLeast(1)

        return months
            .reversed()
            .filterIndexed { position, _ -> position % step == 0 }
            .reversed()
            .map { monthStart -> monthStart.month.getDisplayName(TextStyle.SHORT, locale) }
    }

    /** Days up to the next column's start; the last column is taken to be as long as the one before it. */
    private fun columnDays(column: Int, columnStarts: List<LocalDate>): Int = when {
        column + 1 < columnStarts.size -> columnStarts[column].daysUntil(columnStarts[column + 1])
        column > 0 -> columnStarts[column - 1].daysUntil(columnStarts[column])
        else -> 1
    }.coerceAtLeast(1)

    private fun nextMonth(monthStart: LocalDate): LocalDate = monthStart.plus(1, DateTimeUnit.MONTH)
}