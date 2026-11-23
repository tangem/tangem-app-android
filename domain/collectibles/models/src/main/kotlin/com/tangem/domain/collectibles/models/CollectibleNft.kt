package com.tangem.domain.collectibles.models

import java.math.BigDecimal

/**
 * @property insuredValue appraised value in whole USD
 * @property rarity only the Collector Crypt gacha API sends it; `null` for an inventory NFT read through Moralis
 * @property backImageUrl the on-chain metadata has no back face; `null` until it is loaded from another source
 */
data class CollectibleNft(
    val nftAddress: String,
    val type: Type,
    val name: String?,
    val description: String?,
    val cardName: String?,
    val serialNumber: String?,
    val year: String?,
    val set: String?,
    val grade: Grade?,
    val insuredValue: BigDecimal?,
    val rarity: CollectibleRarity?,
    val frontImageUrl: String?,
    val backImageUrl: String?,
) {

    enum class Type { CARD, SEALED, UNKNOWN }

    /**
     * @property value numeric grade (e.g. `9`)
     * @property label grade as the grader writes it (e.g. `MINT 9`)
     * @property id the grader's certificate number
     * @property gemrate Gemrate's normalized grade (e.g. `g9`)
     */
    data class Grade(
        val company: String,
        val value: String?,
        val label: String?,
        val id: String?,
        val gemrate: String?,
    )
}