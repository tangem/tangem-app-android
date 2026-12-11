package com.tangem.domain.collectibles.models

import java.time.Instant

/**
 * A pack someone has just opened from a gacha machine, and the collectible it gave.
 *
 * @property ownerAddress wallet address of whoever opened the pack
 */
data class CollectibleRecentOpening(
    val nft: CollectibleNft,
    val ownerAddress: String,
    val openedAt: Instant,
)