package com.tangem.features.collectibles.api

/** Which screen collectibles open on — carried by [CollectiblesFeatureEntry]. */
sealed interface CollectiblesStartRoute {

    /** The wallet has no collectibles account yet. */
    data object Onboarding : CollectiblesStartRoute

    /** The wallet's account is already created. */
    data object Main : CollectiblesStartRoute
}