package com.tangem.features.collectibles.api

import com.tangem.common.routing.entity.CollectiblesStartRoute
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class CollectiblesEntry(
    val userWalletId: UserWalletId,
    val startRoute: CollectiblesStartRoute,
) : FeatureEntry