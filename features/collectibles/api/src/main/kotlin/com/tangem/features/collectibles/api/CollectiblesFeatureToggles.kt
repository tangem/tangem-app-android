package com.tangem.features.collectibles.api

interface CollectiblesFeatureToggles {

    val isCollectiblesEnabled: Boolean

    val isBuybackBlockaidValidationEnabled: Boolean

    val isRecentOpeningsEnabled: Boolean
}