package com.tangem.domain.onramp.model

enum class OnrampProcessingTime(val upperBoundSeconds: Long) {
    INSTANT(upperBoundSeconds = 180),
    FROM_3_TO_5_MIN(upperBoundSeconds = 300),
    FROM_5_TO_10_MIN(upperBoundSeconds = 600),
    FROM_10_TO_30_MIN(upperBoundSeconds = 1_800),
    UP_TO_1_HOUR(upperBoundSeconds = 3_600),
    UP_TO_1_DAY(upperBoundSeconds = 86_400),
    UP_TO_3_DAYS(upperBoundSeconds = 259_200),
    ;

    companion object {

        fun fromMaxDuration(maxDurationSeconds: Long?): OnrampProcessingTime? {
            if (maxDurationSeconds == null) return null
            return entries.firstOrNull { maxDurationSeconds <= it.upperBoundSeconds }
        }
    }
}