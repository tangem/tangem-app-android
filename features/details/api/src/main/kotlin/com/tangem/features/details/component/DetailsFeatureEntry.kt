package com.tangem.features.details.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class DetailsFeatureEntry(
    val userWalletId: UserWalletId,
) : FeatureEntry