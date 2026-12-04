package com.tangem.features.collectibles.impl.common.buyback

import com.tangem.domain.collectibles.models.CollectibleBuybackOffer
import com.tangem.domain.collectibles.models.PreparedBuyback
import com.tangem.domain.models.wallet.UserWallet

internal data class PendingBuyback(
    val userWallet: UserWallet,
    val prepared: PreparedBuyback,
    val offer: CollectibleBuybackOffer,
    val nftAddress: String,
)