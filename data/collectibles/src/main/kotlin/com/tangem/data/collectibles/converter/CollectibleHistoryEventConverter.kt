package com.tangem.data.collectibles.converter

import com.tangem.data.collectibles.CollectiblesConst.CENTS_SCALE
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.grow.datasource.collectibles.models.response.CollectiblesHistoryResponse.EventDTO
import com.tangem.grow.datasource.collectibles.models.response.CollectiblesHistoryResponse.EventTypeDTO
import com.tangem.grow.datasource.collectibles.models.response.model.CollectiblesNftDTO
import com.tangem.utils.converter.Converter
import java.time.Instant

/**
 * The event has no id of its own, so it is keyed by its type and its operation: one Collectibles transaction gives a
 * purchase and then an NFT or a refund. Its `txHash` lets it claim the vault transfer it paid or received; an event the
 * backend has no hash for yet is skipped until it has one.
 */
internal object CollectibleHistoryEventConverter : Converter<EventDTO, CollectibleActivityEvent?> {

    @Suppress("CyclomaticComplexMethod")
    override fun convert(value: EventDTO): CollectibleActivityEvent? {
        val occurredAt = runCatching { Instant.parse(value.eventDate) }.getOrNull() ?: return null
        val amount = value.amount?.movePointLeft(CENTS_SCALE)

        return when (value.eventType) {
            EventTypeDTO.PACK_PURCHASED -> {
                val txId = value.txId ?: return null
                CollectibleActivityEvent.PackPurchased(
                    id = "pack-purchased:$txId",
                    occurredAt = occurredAt,
                    txId = txId,
                    txHash = value.purchaseTxHash ?: return null,
                    amount = amount ?: return null,
                    machineName = value.machine?.name ?: return null,
                )
            }
            EventTypeDTO.REFUNDED -> {
                val txId = value.txId ?: return null
                CollectibleActivityEvent.PackRefunded(
                    id = "refunded:$txId",
                    occurredAt = occurredAt,
                    txId = txId,
                    txHash = value.refundedTxHash ?: return null,
                    amount = amount ?: return null,
                    machineName = value.machine?.name ?: return null,
                )
            }
            EventTypeDTO.NFT_RECEIVED -> {
                val txId = value.txId ?: return null
                val card = value.card ?: return null
                CollectibleActivityEvent.NftReceived(
                    id = "nft-received:$txId:${card.nftAddress}",
                    occurredAt = occurredAt,
                    txId = txId,
                    txHash = value.nftSentTxHash ?: return null,
                    card = card.toDomain(),
                    insuredValue = card.insuredValue?.movePointLeft(CENTS_SCALE),
                )
            }
            EventTypeDTO.BUYBACK_INSTANT -> {
                val buybackId = value.buybackId ?: return null
                CollectibleActivityEvent.InstantBuyback(
                    id = "buyback-instant:$buybackId",
                    occurredAt = occurredAt,
                    txId = buybackId,
                    txHash = value.buybackTxHash ?: return null,
                    amount = amount ?: return null,
                    card = value.card?.toDomain() ?: return null,
                )
            }
            EventTypeDTO.BUYBACK_MANUAL -> {
                val buybackId = value.buybackId ?: return null
                CollectibleActivityEvent.ManualBuyback(
                    id = "buyback-manual:$buybackId",
                    occurredAt = occurredAt,
                    txId = buybackId,
                    txHash = value.buybackTxHash ?: return null,
                    amount = amount ?: return null,
                    card = value.card?.toDomain() ?: return null,
                )
            }
            EventTypeDTO.UNKNOWN -> null
        }
    }

    private fun CollectiblesNftDTO.toDomain() =
        CollectibleActivityEvent.Card(year = year, serialNumber = serialNumber, cardName = cardName)
}