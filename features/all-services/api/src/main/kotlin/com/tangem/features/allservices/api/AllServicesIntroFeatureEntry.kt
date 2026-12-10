package com.tangem.features.allservices.api

import com.tangem.core.navigation.FeatureEntry

/**
 * Intro All Services shows before a market section of the shtorka. Continue closes it and opens the section;
 * All Services itself is the only caller.
 */
sealed interface AllServicesIntroFeatureEntry : FeatureEntry {

    data object Cryptocurrencies : AllServicesIntroFeatureEntry

    data object RealWorldAssets : AllServicesIntroFeatureEntry
}