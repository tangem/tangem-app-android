package com.tangem.domain.collectibles.models

import java.math.BigDecimal
import java.time.Instant

/**
 * A confirmed balance operation of the Packs account, as shown in its activity log. Amounts are in USD.
 *
 * @property txId the operation support looks up: the Collectibles transaction or buyback id, the hash for a transfer
 * @property txHash the on-chain transaction
 */
sealed interface CollectibleActivityEvent {

    val id: String
    val occurredAt: Instant
    val txId: String
    val txHash: String

    data class FundsAdded(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val fromAddress: String,
    ) : CollectibleActivityEvent

    data class Withdrawn(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val toAddress: String,
    ) : CollectibleActivityEvent

    data class PackPurchased(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val machineName: String,
    ) : CollectibleActivityEvent

    data class PackRefunded(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val machineName: String,
    ) : CollectibleActivityEvent

    data class InstantBuyback(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val card: Card,
    ) : CollectibleActivityEvent

    data class ManualBuyback(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val amount: BigDecimal,
        val card: Card,
    ) : CollectibleActivityEvent

    data class NftReceived(
        override val id: String,
        override val occurredAt: Instant,
        override val txId: String,
        override val txHash: String,
        val card: Card,
        val insuredValue: BigDecimal?,
    ) : CollectibleActivityEvent

    data class Card(
        val year: String?,
        val serialNumber: String?,
        val cardName: String?,
    )
}

/** The backend's events, newest first. @property nextCursor where the next, older page starts; `null` on the last page */
data class CollectibleActivityEventsPage(
    val events: List<CollectibleActivityEvent>,
    val nextCursor: String?,
)