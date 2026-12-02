package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.CardDTO
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.EventDTO
import com.tangem.data.collectibles.store.CollectiblesActivityLogDTO.Type
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.utils.converter.Converter
import java.time.Instant

internal object CollectibleActivityEventConverter : Converter<EventDTO, CollectibleActivityEvent?> {

    @Suppress("CyclomaticComplexMethod")
    override fun convert(value: EventDTO): CollectibleActivityEvent? {
        val occurredAt = runCatching { Instant.parse(value.occurredAt) }.getOrNull() ?: return null
        val amount = value.amount?.toBigDecimalOrNull()
        val card = value.card?.toDomain()

        return when (value.type) {
            Type.FUNDS_ADDED -> CollectibleActivityEvent.FundsAdded(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                fromAddress = value.address ?: return null,
            )
            Type.WITHDRAWN -> CollectibleActivityEvent.Withdrawn(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                toAddress = value.address ?: return null,
            )
            Type.PACK_PURCHASED -> CollectibleActivityEvent.PackPurchased(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                machineName = value.machineName ?: return null,
            )
            Type.PACK_REFUNDED -> CollectibleActivityEvent.PackRefunded(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                machineName = value.machineName ?: return null,
            )
            Type.INSTANT_BUYBACK -> CollectibleActivityEvent.InstantBuyback(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                card = card ?: return null,
            )
            Type.MANUAL_BUYBACK -> CollectibleActivityEvent.ManualBuyback(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                amount = amount ?: return null,
                card = card ?: return null,
            )
            Type.NFT_RECEIVED -> CollectibleActivityEvent.NftReceived(
                id = value.id,
                occurredAt = occurredAt,
                txId = value.txId,
                txHash = value.txHash,
                card = card ?: return null,
                insuredValue = value.insuredValue?.toBigDecimalOrNull(),
            )
        }
    }

    private fun CardDTO.toDomain() =
        CollectibleActivityEvent.Card(year = year, serialNumber = serialNumber, cardName = cardName)
}