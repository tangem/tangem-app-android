package com.tangem.feature.usedesk.model

import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources

internal fun usedeskAdditionalFields(source: ScreensSources): Map<Long, String> {
    val sourceValue = when (source) {
        ScreensSources.Swap -> "swap"
        ScreensSources.SocialLogin -> "social_login"
        ScreensSources.Predictions -> "polymarket"
        ScreensSources.Collectibles -> "Packs"
        ScreensSources.Receive -> "receive_screen"
        else -> return emptyMap()
    }
    return mapOf(SOURCE_ADDITIONAL_FIELD_ID to sourceValue)
}

private const val SOURCE_ADDITIONAL_FIELD_ID = 245L