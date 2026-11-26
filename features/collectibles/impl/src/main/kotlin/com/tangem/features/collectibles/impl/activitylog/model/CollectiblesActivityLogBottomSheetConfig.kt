package com.tangem.features.collectibles.impl.activitylog.model

import kotlinx.serialization.Serializable

@Serializable
internal sealed interface CollectiblesActivityLogBottomSheetConfig {

    @Serializable
    data class Details(val eventId: String) : CollectiblesActivityLogBottomSheetConfig
}