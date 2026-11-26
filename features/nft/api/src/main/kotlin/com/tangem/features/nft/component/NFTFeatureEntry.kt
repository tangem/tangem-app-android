package com.tangem.features.nft.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class NFTFeatureEntry(
    val userWalletId: UserWalletId,
    val walletName: String,
) : FeatureEntry