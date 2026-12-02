package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.CardDTO
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.EventDTO
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.Type
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.utils.converter.Converter

internal object CollectibleActivityEventDTOConverter : Converter<CollectibleActivityEvent, EventDTO> {

    override fun convert(value: CollectibleActivityEvent): EventDTO {
        val dto = EventDTO(
            type = value.type(),
            id = value.id,
            occurredAt = value.occurredAt.toString(),
            txId = value.txId,
            txHash = value.txHash,
        )

        return when (value) {
            is CollectibleActivityEvent.FundsAdded -> dto.copy(
                amount = value.amount.toPlainString(),
                address = value.fromAddress,
            )
            is CollectibleActivityEvent.Withdrawn -> dto.copy(
                amount = value.amount.toPlainString(),
                address = value.toAddress,
            )
            is CollectibleActivityEvent.PackPurchased -> dto.copy(
                amount = value.amount.toPlainString(),
                machineName = value.machineName,
            )
            is CollectibleActivityEvent.PackRefunded -> dto.copy(
                amount = value.amount.toPlainString(),
                machineName = value.machineName,
            )
            is CollectibleActivityEvent.InstantBuyback -> dto.copy(
                amount = value.amount.toPlainString(),
                card = value.card.toDTO(),
            )
            is CollectibleActivityEvent.ManualBuyback -> dto.copy(
                amount = value.amount.toPlainString(),
                card = value.card.toDTO(),
            )
            is CollectibleActivityEvent.NftReceived -> dto.copy(
                card = value.card.toDTO(),
                insuredValue = value.insuredValue?.toPlainString(),
            )
        }
    }

    private fun CollectibleActivityEvent.type(): Type = when (this) {
        is CollectibleActivityEvent.FundsAdded -> Type.FUNDS_ADDED
        is CollectibleActivityEvent.Withdrawn -> Type.WITHDRAWN
        is CollectibleActivityEvent.PackPurchased -> Type.PACK_PURCHASED
        is CollectibleActivityEvent.PackRefunded -> Type.PACK_REFUNDED
        is CollectibleActivityEvent.InstantBuyback -> Type.INSTANT_BUYBACK
        is CollectibleActivityEvent.ManualBuyback -> Type.MANUAL_BUYBACK
        is CollectibleActivityEvent.NftReceived -> Type.NFT_RECEIVED
    }

    private fun CollectibleActivityEvent.Card.toDTO() =
        CardDTO(year = year, serialNumber = serialNumber, cardName = cardName)
}