package com.tangem.domain.collectibles.activitylog

import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer

/**
 * One timeline out of the vault's transfers and the backend's events. A backend event claims the transfer of its
 * transaction, since it knows what the transfer paid for; an unclaimed transfer is a deposit or a withdrawal.
 */
fun mergeCollectibleActivity(
    transfers: List<CollectibleVaultTransfer>,
    historyEvents: List<CollectibleActivityEvent>,
): List<CollectibleActivityEvent> {
    val claimedHashes = historyEvents.mapTo(mutableSetOf(), CollectibleActivityEvent::txHash)
    val unclaimed = transfers
        .filterNot { transfer -> transfer.txHash in claimedHashes }
        .map(CollectibleVaultTransfer::toActivityEvent)
    return (historyEvents + unclaimed).sortedByDescending(CollectibleActivityEvent::occurredAt)
}

private fun CollectibleVaultTransfer.toActivityEvent(): CollectibleActivityEvent = if (isOutgoing) {
    CollectibleActivityEvent.Withdrawn(
        id = txHash,
        occurredAt = occurredAt,
        txId = txHash,
        txHash = txHash,
        amount = amount,
        toAddress = counterpartyAddress,
    )
} else {
    CollectibleActivityEvent.FundsAdded(
        id = txHash,
        occurredAt = occurredAt,
        txId = txHash,
        txHash = txHash,
        amount = amount,
        fromAddress = counterpartyAddress,
    )
}