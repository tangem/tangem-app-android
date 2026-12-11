package com.tangem.features.collectibles.api

import com.tangem.core.navigation.FeatureEntry

/**
 * Opens collectibles on the onboarding with no wallet chosen yet, whether or not the user already has an account.
 * "Create account" asks for the wallet: one that already has an account opens it, any other one gets an account

 *
 * Use [CollectiblesFeatureEntry] instead when the wallet is already known.
 */
data class CollectiblesChooseWalletFeatureEntry(val source: CollectiblesEntrySource) : FeatureEntry