package com.tangem.features.nft.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class NFTEntry(
    val userWalletId: UserWalletId,
    val walletName: String,
) : FeatureEntry