package com.tangem.grow.datasource.collectibles.models.response

import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RecentWinnersResponse(
    @SerialName("nfts")
    val nfts: List<RecentWinnerDTO>,
) {

    @Serializable
    data class RecentWinnerDTO(
        @SerialName("winner")
        val winner: String,
        @SerialName("timestamp")
        val timestamp: String,
        @SerialName("nft")
        val nft: CollectiblesNftDTO,
    )
}