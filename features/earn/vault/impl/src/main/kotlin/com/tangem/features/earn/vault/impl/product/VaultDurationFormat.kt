package com.tangem.features.earn.vault.impl.product

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Lokalise has no plural per time unit, so the strings take a whole duration that the platform formats */
internal object VaultDurationFormat {

    fun format(duration: Duration): String {
        val parts = duration.toLockDuration()
        val measures = listOfNotNull(
            Measure(parts.days, MeasureUnit.DAY).takeIf { parts.days > 0 },
            Measure(parts.hours, MeasureUnit.HOUR).takeIf { parts.hours > 0 },
            Measure(parts.minutes, MeasureUnit.MINUTE).takeIf { parts.minutes > 0 },
        )
        return MeasureFormat.getInstance(Locale.getDefault(), MeasureFormat.FormatWidth.WIDE)
            .formatMeasures(*measures.toTypedArray())
    }
}

internal data class VaultLockDuration(val days: Int, val hours: Int, val minutes: Int)

/** At most two units, the smaller rounded up, so an unlock is never promised earlier than the vault allows */
internal fun Duration.toLockDuration(): VaultLockDuration {
    val rounded = toWholeMinutesUp().coerceAtLeast(1).minutes
    return rounded.toComponents { days, hours, minutes, _, _ ->
        if (days == 0L) {
            VaultLockDuration(days = 0, hours = hours, minutes = minutes)
        } else {
            val roundedUp = days.days + hours.hours + if (minutes > 0) 1.hours else Duration.ZERO
            roundedUp.toComponents { wholeDays, wholeHours, _, _, _ ->
                VaultLockDuration(days = wholeDays.toInt(), hours = wholeHours, minutes = 0)
            }
        }
    }
}