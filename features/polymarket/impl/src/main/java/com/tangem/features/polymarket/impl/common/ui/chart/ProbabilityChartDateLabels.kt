package com.tangem.features.polymarket.impl.common.ui.chart

import android.icu.text.SimpleDateFormat
import android.text.format.DateFormat
import com.tangem.core.ui.utils.DateTimeFormatters
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import java.util.Date
import java.util.Locale

internal class ProbabilityChartDateFormats(
    val time: (Long) -> String,
    val day: (Long) -> String,
    val month: (Long) -> String,
    val monthYear: (Long) -> String,
    val dayTime: (Long) -> String,
    val zone: DateTimeZone,
) {

    companion object {
        fun current(): ProbabilityChartDateFormats = ProbabilityChartDateFormats(
            time = DateTimeFormatters.timeFormatter::print,
            day = DateTimeFormatters.dateMMMd::print,
            month = standaloneMonthFormat(skeleton = "MMM"),
            monthYear = standaloneMonthFormat(skeleton = "MMMyyyy"),
            dayTime = DateTimeFormatters.getBestFormatterBySkeleton("MMM d HH:mm")::print,
            zone = DateTimeZone.getDefault(),
        )

        private fun standaloneMonthFormat(skeleton: String): (Long) -> String {
            val locale = Locale.getDefault()
            val format = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            return { millis -> format.format(Date(millis)) }
        }
    }
}

internal fun probabilityChartDateLabels(start: Long, end: Long, formats: ProbabilityChartDateFormats): List<String> {
    if (end <= start) return emptyList()
    val span = end - start
    val dates = List(LABEL_COUNT) { index -> start + span * index / (LABEL_COUNT - 1) }
    if (span < DAY_MILLIS) return dates.map(formats.time)

    val candidates = sequence {
        if (span >= MONTH_LABELS_SPAN_MILLIS) {
            val isSameYear = DateTime(start, formats.zone).year == DateTime(end, formats.zone).year
            yield(dates.map(if (isSameYear) formats.month else formats.monthYear))
        }
        yield(dates.map(formats.day))
        yield(dates.dayChangeLabels(formats))
    }
    return candidates.firstOrNull { it.distinct().size == it.size } ?: dates.map(formats.dayTime)
}

private fun List<Long>.dayChangeLabels(formats: ProbabilityChartDateFormats): List<String> = mapIndexed { index, date ->
    val isNewDay = index == 0 || LocalDate(date, formats.zone) != LocalDate(this[index - 1], formats.zone)
    if (isNewDay) formats.day(date) else formats.time(date)
}

private const val LABEL_COUNT = 4
private const val DAY_MILLIS = 24 * 60 * 60 * 1000L
private const val MONTH_LABELS_SPAN_MILLIS = 60 * DAY_MILLIS