package com.tangem.features.polymarket.impl.crypto.model

import com.tangem.core.ui.utils.DateTimeFormatters
import org.joda.time.DateTime
import javax.inject.Inject

/** Moments of an Up/Down window written in the device's time zone and locale. */
internal interface PolymarketCryptoClockFormat {

    /** The time of day, with the date in front when [atMillis] does not fall on the day of [nowMillis]. */
    fun clock(atMillis: Long, nowMillis: Long): String

    fun day(atMillis: Long): String

    /** The time of day with seconds, as the chart's time axis shows it. */
    fun seconds(atMillis: Long): String
}

internal class DevicePolymarketCryptoClockFormat @Inject constructor() : PolymarketCryptoClockFormat {

    private val secondsFormatter by lazy { DateTimeFormatters.getBestFormatterBySkeleton(SECONDS_SKELETON) }

    override fun clock(atMillis: Long, nowMillis: Long): String {
        val moment = DateTime(atMillis)
        val time = DateTimeFormatters.timeFormatter.print(moment)
        val isToday = moment.toLocalDate() == DateTime(nowMillis).toLocalDate()
        return if (isToday) time else "${day(atMillis)}, $time"
    }

    override fun day(atMillis: Long): String = DateTimeFormatters.dateMMMd.print(DateTime(atMillis))

    override fun seconds(atMillis: Long): String = secondsFormatter.print(DateTime(atMillis))

    private companion object {
        const val SECONDS_SKELETON = "Hms"
    }
}