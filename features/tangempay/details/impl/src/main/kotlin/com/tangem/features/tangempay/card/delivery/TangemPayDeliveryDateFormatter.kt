package com.tangem.features.tangempay.card.delivery

import com.tangem.core.ui.utils.DateTimeFormatters
import org.joda.time.LocalDate
import java.util.Locale

internal object TangemPayDeliveryDateFormatter {

    private const val SAME_YEAR_SKELETON = "MMM d"
    private const val OTHER_YEAR_SKELETON = "MMM d, yyyy"
    private const val SPACE = ' '
    private const val NO_BREAK_SPACE = ' '

    fun format(date: LocalDate, today: LocalDate, locale: Locale): String {
        val skeleton = if (date.year == today.year) SAME_YEAR_SKELETON else OTHER_YEAR_SKELETON
        return DateTimeFormatters.getBestFormatterBySkeleton(skeleton = skeleton, locale = locale)
            .print(date)
            .replace(SPACE, NO_BREAK_SPACE)
    }
}