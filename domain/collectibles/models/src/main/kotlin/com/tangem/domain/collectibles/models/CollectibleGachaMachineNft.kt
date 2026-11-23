package com.tangem.domain.collectibles.models

import java.math.BigDecimal

data class CollectibleGachaMachineNftsListConfig(val externalId: String)

/**
 * One page of a machine's prize pool.
 *
 * @property nextCursor keyset token of the next page, `null` on the last one
 */
data class CollectibleGachaMachineNftsPage(
    val nfts: List<CollectibleGachaMachineNft>,
    val nextCursor: String?,
    val hasMore: Boolean,
)

/**
 * A collectible sitting in a machine's prize pool.
 *
 * @property insuredValue appraised value in whole currency units. The wire format is cents, so the
 *   data layer divides by 100 — see `MachineNftConverter`.
 * @property rarity `null` when the backend sends no rarity, or one this version does not know.
 * @property grade grader and grade joined for display (e.g. `PSA 10`); `null` when the collectible is ungraded.
 */
data class CollectibleGachaMachineNft(
    val nftAddress: String,
    val year: String?,
    val serialNumber: String?,
    val cardName: String?,
    val rarity: CollectibleRarity?,
    val grade: Grade?,
    val frontImageUrl: String?,
    val backImageUrl: String?,
    val insuredValue: BigDecimal?,
) {

    data class Grade(val company: String, val value: String)
}