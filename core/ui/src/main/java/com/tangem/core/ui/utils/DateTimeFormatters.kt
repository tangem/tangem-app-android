package com.tangem.core.ui.utils

import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.TimeZone
import android.text.format.DateFormat
import com.tangem.core.ui.utils.DateTimeFormatters.dateDDMMYYYY
import com.tangem.core.ui.utils.DateTimeFormatters.dateMMMdd
import com.tangem.core.ui.utils.DateTimeFormatters.dateTimeFormatter
import com.tangem.core.ui.utils.DateTimeFormatters.dateYYYY
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate
import org.joda.time.format.DateTimeFormat
import org.joda.time.format.DateTimeFormatter
import org.joda.time.format.DateTimeFormatterBuilder
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Suppress("MagicNumber")
object DateTimeFormatters {

    /**
     * Determine if the time is in 12-hour format ("10:00 PM") for the current locale.
     */
    private val is12HourFormat by lazy {
        /**
         * Two SS means, SHORT style for date and time.
         * If pattern contains "a", it means time is in 12 hour format.
         * [Documentation](https://www.joda.org/joda-time/apidocs/org/joda/time/format/DateTimeFormat.html)
         */
        DateTimeFormat.patternForStyle("SS", Locale.getDefault()).contains("a")
    }

    /**
     * Example: "12:00 PM", "12:00"
     */
    val timeFormatter: DateTimeFormatter by lazy {
        if (is12HourFormat) {
            DateTimeFormatterBuilder()
                .appendClockhourOfHalfday(1)
                .appendLiteral(':')
                .appendMinuteOfHour(2)
                .appendLiteral(" ")
                .appendHalfdayOfDayText()
                .toFormatter()
                .withLocale(Locale.getDefault())
        } else {
            DateTimeFormatterBuilder()
                .appendHourOfDay(2)
                .appendLiteral(':')
                .appendMinuteOfHour(2)
                .toFormatter()
                .withLocale(Locale.getDefault())
        }
    }

    /**
     * Example: "1 Jun, 2020", "1 Jun, 2020"
     */
    val dateFormatter: DateTimeFormatter by lazy {
        DateTimeFormatterBuilder()
            .appendDayOfMonth(1)
            .appendLiteral(' ')
            .appendMonthOfYearShortText()
            .appendLiteral(", ")
            .appendYear(4, 4)
            .toFormatter()
            .withLocale(Locale.getDefault())
    }

    /**
     * Example: "31.06.2020", "06/31/2020"
     */
    val dateDDMMYYYY: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("dd.MM.yyyy")
    }

    /**
     * Example: "Jun 31, 2020", "31 Jun, 2020"
     */
    val dateMMMdd: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("MMM dd")
    }

    /**
     * Example: "Jun 1, 2020", "1 Jun 2020"
     */
    val dateMMMdYYYY: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("MMM d, yyyy")
    }

    /**
     * Example: "Jun 1, 2020, 14:30", "1 Jun 2020, 2:30 PM"
     */
    val dateTimeMMMdYYYY: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("MMM d, yyyy HH:mm")
    }

    
    val dateMMMd: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("MMM d")
    }

    
    val dateMMMMdYYYY: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("MMMM d, yyyy")
    }

    /**
     * Example: "2020"
     */
    val dateYYYY: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("yyyy")
    }

    /**
     * Example: "June 31"
     */
    val dateDMMM: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("d MMMM")
    }

    /**
     * Example: "31.06.2020 12:00", "06/31/2020 12:00", "06/31/2020 12:00 PM"
     */
    val dateTimeFormatter: DateTimeFormatter by lazy {
        getBestFormatterBySkeleton("dd.MM.yyyy HH:mm")
    }

    /**
     * Local full date formatter (e.g., "dd MMMM, HH:mm")
     */
    val localFullDate: DateTimeFormatter by lazy {
        val locale = Locale.getDefault()
        val datePattern = icuPatternToJodaPattern(DateFormat.getBestDateTimePattern(locale, "d MMMM"))
        val timeSkeleton = if (is12HourFormat) "h:mm a" else "HH:mm"
        val timePattern = icuPatternToJodaPattern(DateFormat.getBestDateTimePattern(locale, timeSkeleton))
        val fullPattern = "$datePattern, $timePattern"
        DateTimeFormatterBuilder()
            .appendPattern(fullPattern)
            .toFormatter()
            .withLocale(locale)
    }

    fun formatDate(date: DateTime, formatter: DateTimeFormatter = dateFormatter): String {
        return formatter.print(date)
    }

    
    fun formatStandaloneShortMonth(date: DateTime): String {
        return Month.of(date.monthOfYear).getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault())
    }

    
    fun formatStandaloneMonth(date: DateTime): String {
        return Month.of(date.monthOfYear).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
    }

    
    fun formatDateRange(start: LocalDate, end: LocalDate, skeleton: String): String {
        return DateIntervalFormat.getInstance(skeleton, Locale.getDefault())
            .apply { timeZone = TimeZone.GMT_ZONE }
            .format(DateInterval(start.toUtcMillis(), end.toUtcMillis()))
    }

    private fun LocalDate.toUtcMillis(): Long = toDateTimeAtStartOfDay(DateTimeZone.UTC).millis

    /**
     * Returns the best date and time format pattern for the given skeleton and the current locale.
     * (In API version < 24, there may be some problems with getting the best date and time format pattern.)
     *
     * @param skeleton The skeleton is an alternative to the pattern. The difference is that the pattern rigidly
     * defines the date/time format, while the skeleton specifies only the date/time components (year, month, day, etc.)
     * So the order of the components and separators (space, comma, etc.) is not taken into account.
     * @param locale The locale of the pattern and of the month and day names.
     * @see [dateYYYY], [dateMMMdd], [dateDDMMYYYY], [dateTimeFormatter]
     */
    fun getBestFormatterBySkeleton(skeleton: String, locale: Locale = Locale.getDefault()): DateTimeFormatter {
        val skeletonWithLocale = skeleton.replaceHourLetters()
        val icuPattern = DateFormat.getBestDateTimePattern(locale, skeletonWithLocale)
        val jodaPattern = icuPatternToJodaPattern(icuPattern)

        return DateTimeFormatterBuilder()
            .appendPattern(jodaPattern)
            .toFormatter()
            .withLocale(locale)
    }

    /**
     * Converts ICU date/time pattern (from [DateFormat.getBestDateTimePattern]) to Joda-Time compatible pattern.
     */
    internal fun icuPatternToJodaPattern(icuPattern: String): String {
        return icuPattern
            .replace("LLLL", "MMMM")
            .replace("LLL", "MMM")
            .replace("LL", "MM")
            .replace("L", "M")
    }

    private fun String.replaceHourLetters(): String {
        return if (is12HourFormat) {
            this.replace('H', 'h').replace('k', 'K')
        } else {
            this.replace('h', 'H').replace('K', 'k')
        }
    }
}