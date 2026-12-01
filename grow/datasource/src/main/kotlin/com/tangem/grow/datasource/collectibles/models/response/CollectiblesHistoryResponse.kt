package com.tangem.grow.datasource.collectibles.models.response

import com.tangem.domain.models.serialization.SerializedBigDecimal
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.grow.datasource.collectibles.models.response.model.MachineSummaryDTO
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Response for GET /api/v1/history: the user's Collectibles events, newest first. */
@Serializable
data class CollectiblesHistoryResponse(
    @SerialName("events")
    val events: List<EventDTO>,
    @SerialName("hasMore")
    val hasMore: Boolean,
    @SerialName("nextCursor")
    val nextCursor: String? = null,
) {

    /**
     * One event of any type, flat: the fields a type has no use for stay `null`.
     *
     * @property txId the Collectibles transaction of a purchase, its refund or its NFT, not an on-chain hash
     * @property amount USD **in cents**
     */
    @Serializable
    data class EventDTO(
        @SerialName("eventType")
        val eventType: EventTypeDTO = EventTypeDTO.UNKNOWN,
        @SerialName("eventDate")
        val eventDate: String,
        @SerialName("txId")
        val txId: String? = null,
        @SerialName("buybackId")
        val buybackId: String? = null,
        @SerialName("purchaseTxHash")
        val purchaseTxHash: String? = null,
        @SerialName("refundedTxHash")
        val refundedTxHash: String? = null,
        @SerialName("buybackTxHash")
        val buybackTxHash: String? = null,
        @SerialName("nftSentTxHash")
        val nftSentTxHash: String? = null,
        @SerialName("machine")
        val machine: MachineSummaryDTO? = null,
        @SerialName("amount")
        val amount: SerializedBigDecimal? = null,
        @SerialName("card")
        val card: CollectiblesNftDTO? = null,
    )

    @Serializable
    enum class EventTypeDTO {
        @SerialName("pack-purchased")
        PACK_PURCHASED,

        @SerialName("refunded")
        REFUNDED,

        @SerialName("nft-received")
        NFT_RECEIVED,

        @SerialName("buyback-instant")
        BUYBACK_INSTANT,

        @SerialName("buyback-manual")
        BUYBACK_MANUAL,

        /** Not a wire value: a type this build does not know is coerced to this default by `NetworkJsonFactory`. */
        UNKNOWN,
    }
}