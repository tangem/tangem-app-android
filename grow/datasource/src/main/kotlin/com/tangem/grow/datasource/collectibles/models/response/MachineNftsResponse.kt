package com.tangem.grow.datasource.collectibles.models.response

import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Response for GET /api/v1/machine/{externalId}/nfts
 *
 * @property nextCursor keyset token of the next page, `null` on the last one
 */
@Serializable
data class MachineNftsResponse(
    @SerialName("nfts")
    val nfts: List<CollectiblesNftDTO>,
    @SerialName("hasMore")
    val hasMore: Boolean,
    @SerialName("limit")
    val limit: Int,
    @SerialName("nextCursor")
    val nextCursor: String? = null,
)