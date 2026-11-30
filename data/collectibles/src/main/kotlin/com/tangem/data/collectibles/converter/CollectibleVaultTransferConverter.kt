package com.tangem.data.collectibles.converter

import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.DestinationType
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.SourceType
import com.tangem.blockchain.transactionhistory.models.TransactionHistoryItem.TransactionStatus
import com.tangem.domain.collectibles.models.CollectibleVaultTransfer
import com.tangem.utils.converter.Converter
import java.time.Instant

internal object CollectibleVaultTransferConverter : Converter<TransactionHistoryItem, CollectibleVaultTransfer?> {

    override fun convert(value: TransactionHistoryItem): CollectibleVaultTransfer? {
        if (value.status != TransactionStatus.Confirmed) return null

        val amount = value.amount.value ?: return null
        val counterparty = if (value.isOutgoing) {
            (value.destinationType as? DestinationType.Single)?.addressType?.address
        } else {
            (value.sourceType as? SourceType.Single)?.address
        } ?: return null

        return CollectibleVaultTransfer(
            txHash = value.txHash,
            occurredAt = Instant.ofEpochMilli(value.timestamp),
            isOutgoing = value.isOutgoing,
            amount = amount,
            counterpartyAddress = counterparty,
        )
    }
}