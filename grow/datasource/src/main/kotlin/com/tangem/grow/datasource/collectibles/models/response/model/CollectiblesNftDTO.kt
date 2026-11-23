package com.tangem.grow.datasource.collectibles.models.response.model

import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A collectible card from the gacha API: a prize pool entry or any NFT's metadata (the latter without [rarity]).
 *
 * @property insuredValue appraised value **in cents** — 240 means $2.40.
 * @property gradingCompany grader that slabbed the card (e.g. `PSA`); absent for an ungraded collectible.
 */
@Serializable
data class CollectiblesNftDTO(
    @SerialName("nftAddress")
    val nftAddress: String,
    @SerialName("gradingCompany")
    val gradingCompany: String?,
    @SerialName("theGrade")
    val grade: String?,
    @SerialName("gradeNum")
    val gradeNum: String?,
    @SerialName("gradingId")
    val gradingId: String?,
    @SerialName("imageFront")
    val imageFront: String?,
    @SerialName("imageBack")
    val imageBack: String?,
    @SerialName("rarity")
    val rarity: String?,
    @SerialName("year")
    val year: String?,
    @SerialName("cardName")
    val cardName: String?,
    @SerialName("serialNumber")
    val serialNumber: String?,
    @SerialName("insuredValue")
    val insuredValue: SerializedBigDecimal?,
)