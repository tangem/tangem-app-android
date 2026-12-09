package com.tangem.features.collectibles.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

/**
 * Opens the collectibles of [userWalletId]. To let the user choose the wallet on the onboarding, push
 * [CollectiblesChooseWalletFeatureEntry].
 */
data class CollectiblesFeatureEntry(
    val userWalletId: UserWalletId,
    val startRoute: CollectiblesStartRoute,
    val source: CollectiblesEntrySource,
) : FeatureEntry