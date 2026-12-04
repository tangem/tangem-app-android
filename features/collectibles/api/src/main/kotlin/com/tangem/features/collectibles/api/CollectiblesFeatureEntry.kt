package com.tangem.features.collectibles.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class CollectiblesFeatureEntry(
    val userWalletId: UserWalletId,
    val startRoute: CollectiblesStartRoute,
    val source: CollectiblesEntrySource,
) : FeatureEntry