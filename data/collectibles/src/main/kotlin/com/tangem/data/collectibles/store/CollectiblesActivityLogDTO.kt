package com.tangem.data.collectibles.store

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CollectiblesActivityLogDTO(
    @SerialName("eventsByWallet")
    val eventsByWallet: Map<String, List<EventDTO>> = emptyMap(),
) {

    /**
     * One event of any type, flat: the fields a type has no use for stay `null`.
     *
     * @property occurredAt ISO-8601 instant
     * @property amount USD as a plain decimal string
     * @property address the counterparty of a deposit or a withdrawal
     */
    @Serializable
    data class EventDTO(
        @SerialName("type")
        val type: Type,
        @SerialName("id")
        val id: String,
        @SerialName("occurredAt")
        val occurredAt: String,
        @SerialName("txId")
        val txId: String,
        @SerialName("txHash")
        val txHash: String,
        @SerialName("amount")
        val amount: String? = null,
        @SerialName("address")
        val address: String? = null,
        @SerialName("machineName")
        val machineName: String? = null,
        @SerialName("card")
        val card: CardDTO? = null,
        @SerialName("insuredValue")
        val insuredValue: String? = null,
    )

    @Serializable
    enum class Type {
        @SerialName("funds_added")
        FUNDS_ADDED,

        @SerialName("withdrawn")
        WITHDRAWN,

        @SerialName("pack_purchased")
        PACK_PURCHASED,

        @SerialName("pack_refunded")
        PACK_REFUNDED,

        @SerialName("instant_buyback")
        INSTANT_BUYBACK,

        @SerialName("manual_buyback")
        MANUAL_BUYBACK,

        @SerialName("nft_received")
        NFT_RECEIVED,
    }

    @Serializable
    data class CardDTO(
        @SerialName("year")
        val year: String? = null,
        @SerialName("serialNumber")
        val serialNumber: String? = null,
        @SerialName("cardName")
        val cardName: String? = null,
    )
}