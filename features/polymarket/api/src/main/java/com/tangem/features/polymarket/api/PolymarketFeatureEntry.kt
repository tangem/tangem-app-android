package com.tangem.features.polymarket.api

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class PolymarketFeatureEntry(
    val userWalletId: UserWalletId? = null,
    val isFromDeeplink: Boolean = false,
) : FeatureEntry