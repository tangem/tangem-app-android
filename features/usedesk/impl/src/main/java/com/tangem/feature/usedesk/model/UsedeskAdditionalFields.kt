package com.tangem.feature.usedesk.model

import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.domain.feedback.models.SupportChatSwapInfo

internal class UsedeskAdditionalFields {

    fun build(source: ScreensSources, swap: SupportChatSwapInfo?): Map<Long, String> = buildMap {
        sourceValueFor(source)?.let { put(SOURCE_FIELD_ID, it) }
        if (swap != null) {
            put(SWAP_ID_FIELD_ID, swap.swapId)
            put(SWAP_DETAILS_FIELD_ID, swap.details)
            put(SWAP_ROUTE_FIELD_ID, swap.route)
            put(SWAP_AMOUNTS_FIELD_ID, swap.amounts)
            put(SWAP_HASHES_FIELD_ID, swap.hashes)
            put(SWAP_ADDRESSES_FIELD_ID, swap.addresses)
        }
    }

    private fun sourceValueFor(source: ScreensSources): String? = when (source) {
        ScreensSources.Swap -> SWAP_SOURCE_VALUE
        ScreensSources.SocialLogin -> SOCIAL_LOGIN_SOURCE_VALUE
        ScreensSources.Predictions -> PREDICTIONS_SOURCE_VALUE
        ScreensSources.Collectibles -> COLLECTIBLES_SOURCE_VALUE
        ScreensSources.Receive -> RECEIVE_SOURCE_VALUE
        else -> null
    }

    private companion object {
        const val SOURCE_FIELD_ID = 245L
        const val SWAP_ID_FIELD_ID = 275L
        const val SWAP_DETAILS_FIELD_ID = 276L
        const val SWAP_ROUTE_FIELD_ID = 277L
        const val SWAP_AMOUNTS_FIELD_ID = 278L
        const val SWAP_HASHES_FIELD_ID = 279L
        const val SWAP_ADDRESSES_FIELD_ID = 280L
        const val SWAP_SOURCE_VALUE = "swap"
        const val SOCIAL_LOGIN_SOURCE_VALUE = "social_login"
        const val PREDICTIONS_SOURCE_VALUE = "polymarket"
        const val COLLECTIBLES_SOURCE_VALUE = "Packs"
        const val RECEIVE_SOURCE_VALUE = "receive_screen"
    }
}