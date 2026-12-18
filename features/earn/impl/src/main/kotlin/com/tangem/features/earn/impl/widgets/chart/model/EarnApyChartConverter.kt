package com.tangem.features.earn.impl.widgets.chart.model

import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.impl.widgets.chart.EarnApyChartComponent
import com.tangem.features.earn.impl.widgets.chart.ui.state.EarnApyAverageUM
import com.tangem.features.earn.impl.widgets.chart.ui.state.EarnApyBarUM
import com.tangem.features.earn.impl.widgets.chart.ui.state.EarnApyChartUM
import com.tangem.features.earn.product.api.product.EarnApyHistory
import com.tangem.features.earn.product.api.product.EarnApyPoint
import com.tangem.features.earn.product.api.product.EarnPeriod
import com.tangem.features.earn.product.api.rate.formatEarnRate
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDate
import kotlinx.datetime.toLocalDateTime
import java.math.BigDecimal
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import javax.inject.Inject
import com.tangem.core.res.R as CoreR

internal class EarnApyChartConverter @Inject constructor() {

    @Suppress("LongParameterList")
    fun convert(
        params: EarnApyChartComponent.Params,
        period: EarnPeriod,
        history: EarnApyHistory,
        onPeriodClick: (EarnPeriod) -> Unit,
        onBarSelected: (Int?) -> Unit,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        locale: Locale = Locale.getDefault(),
    ): EarnApyChartUM {
        val current = params.currentRate.value
        val dateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        val pointsOldestFirst = history.points.sortedBy(EarnApyPoint::at)
        val dates = pointsOldestFirst.map { it.at.toLocalDateTime(timeZone).date }
        val bars = pointsOldestFirst.mapIndexed { index, point ->
            val rate = point.rate.fraction.formatEarnRate(locale)
            val date = dates[index].toJavaLocalDate().format(dateFormatter)

            EarnApyBarUM(value = point.rate.fraction.toPercent(), tooltip = stringReference("$rate% · $date"))
        }

        val header = header(
            params = params,
            rate = current,
            period = period,
            onPeriodClick = onPeriodClick,
            onBarSelected = onBarSelected,
            locale = locale,
        )

        return header.copy(
            bars = bars.toImmutableList(),
            scale = EarnApyChartAxis.scaleOf(
                lowestColumn = bars.minOfOrNull(EarnApyBarUM::value) ?: 0.0,
                tallestColumn = bars.maxOfOrNull(EarnApyBarUM::value) ?: 0.0,
            ),
            average = history.average?.let { fraction ->
                average(fraction = fraction, type = current?.type ?: params.rateType, locale = locale)
            },
            xLabels = EarnApyChartAxis.monthLabels(columnStarts = dates, locale = locale).toImmutableList(),
            emptyStartBars = history.emptyStartPoints,
        )
    }

    fun updateRate(
        state: EarnApyChartUM,
        rate: EarnProductRate?,
        rateType: EarnRateType,
        locale: Locale = Locale.getDefault(),
    ): EarnApyChartUM {
        val type = rate?.type ?: rateType

        return state.copy(
            rateTitle = rateTitle(type),
            currentRate = currentRate(rate, locale),
            average = state.average?.copy(title = averageTitle(type)),
        )
    }

    fun loading(
        params: EarnApyChartComponent.Params,
        period: EarnPeriod,
        onPeriodClick: (EarnPeriod) -> Unit,
        onBarSelected: (Int?) -> Unit,
        locale: Locale = Locale.getDefault(),
    ): EarnApyChartUM = header(
        params = params,
        rate = params.currentRate.value,
        period = period,
        onPeriodClick = onPeriodClick,
        onBarSelected = onBarSelected,
        locale = locale,
    ).copy(isLoading = true)

    fun failed(
        params: EarnApyChartComponent.Params,
        period: EarnPeriod,
        onPeriodClick: (EarnPeriod) -> Unit,
        onBarSelected: (Int?) -> Unit,
        locale: Locale = Locale.getDefault(),
    ): EarnApyChartUM = header(
        params = params,
        rate = params.currentRate.value,
        period = period,
        onPeriodClick = onPeriodClick,
        onBarSelected = onBarSelected,
        locale = locale,
    )

    @Suppress("LongParameterList")
    private fun header(
        params: EarnApyChartComponent.Params,
        rate: EarnProductRate?,
        period: EarnPeriod,
        onPeriodClick: (EarnPeriod) -> Unit,
        onBarSelected: (Int?) -> Unit,
        locale: Locale,
    ) = EarnApyChartUM(
        periods = params.periods
            .map { item ->
                TangemSegmentedControl.Item(
                    id = item.id,
                    label = item.label,
                    isSelected = item.id == period.id,
                    onClick = { onPeriodClick(item) },
                )
            }
            .toImmutableList(),
        rateTitle = rateTitle(rate?.type ?: params.rateType),
        currentRate = currentRate(rate, locale),
        bars = persistentListOf(),
        scale = EarnApyChartAxis.scaleOf(lowestColumn = 0.0, tallestColumn = 0.0),
        average = null,
        xLabels = persistentListOf(),
        selectedBar = null,
        isLoading = false,
        onBarSelected = onBarSelected,
        onCalculatorClick = params.callback
            ?.takeIf { params.hasCalculator }
            ?.let { callback -> { callback.onCalculatorClick() } },
        isAverageInHeader = params.isAverageInHeader,
    )

    private fun currentRate(rate: EarnProductRate?, locale: Locale): TextReference = if (rate == null) {
        resourceReference(CoreR.string.earn_apy_not_available)
    } else {
        stringReference("${rate.fraction.formatEarnRate(locale)}%")
    }

    private fun rateTitle(type: EarnRateType): TextReference = when (type) {
        EarnRateType.APY -> resourceReference(CoreR.string.yield_module_earn_sheet_current_apy_title)
        EarnRateType.APR -> resourceReference(CoreR.string.earn_chart_current_apr)
    }

    private fun averageTitle(type: EarnRateType): TextReference = when (type) {
        EarnRateType.APY -> resourceReference(CoreR.string.yield_module_incentive_chart_average_apy)
        EarnRateType.APR -> resourceReference(CoreR.string.earn_chart_average_apr)
    }

    private fun average(fraction: BigDecimal, type: EarnRateType, locale: Locale): EarnApyAverageUM {
        val rate = "${fraction.formatEarnRate(locale)}%"

        return EarnApyAverageUM(
            value = fraction.toPercent(),
            text = resourceReference(
                id = CoreR.string.yield_module_rate_info_sheet_chart_average,
                formatArgs = wrappedList(rate),
            ),
            title = averageTitle(type),
            rate = stringReference(rate),
        )
    }

    private fun BigDecimal.toPercent(): Double = multiply(PERCENT).toDouble()

    private companion object {
        val PERCENT = BigDecimal(100)
    }
}