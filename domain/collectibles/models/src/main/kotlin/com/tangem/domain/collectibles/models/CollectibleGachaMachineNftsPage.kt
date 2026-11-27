package com.tangem.domain.collectibles.models

data class CollectibleGachaMachineNftsListConfig(val externalId: String)

/**
 * One page of a machine's prize pool.
 *
 * @property nextCursor keyset token of the next page, `null` on the last one
 */
data class CollectibleGachaMachineNftsPage(
    val nfts: List<CollectibleNft>,
    val nextCursor: String?,
    val hasMore: Boolean,
)