package com.tangem.domain.tangempay.utils

import org.joda.time.DateTime
import org.joda.time.DateTimeConstants
import org.joda.time.DateTimeZone
import org.joda.time.LocalDate

internal object PlasticCardDeliveryDateCalculator {

    private const val DELIVERY_BUSINESS_DAYS = 15

    fun expectedDate(orderCreatedAt: DateTime, zone: DateTimeZone): LocalDate {
        var date = orderCreatedAt.withZone(zone).toLocalDate()
        var businessDays = 0
        while (businessDays < DELIVERY_BUSINESS_DAYS) {
            date = date.plusDays(1)
            if (date.isBusinessDay()) businessDays++
        }
        return date
    }

    private fun LocalDate.isBusinessDay(): Boolean {
        return dayOfWeek != DateTimeConstants.SATURDAY && dayOfWeek != DateTimeConstants.SUNDAY
    }
}