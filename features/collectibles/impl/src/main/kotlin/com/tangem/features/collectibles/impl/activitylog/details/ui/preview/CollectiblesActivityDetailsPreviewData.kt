package com.tangem.features.collectibles.impl.activitylog.details.ui.preview

import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.activitylog.details.model.converter.CollectiblesActivityDetailsConverter
import com.tangem.features.collectibles.impl.activitylog.details.ui.state.CollectiblesActivityDetailsUM
import java.math.BigDecimal
import java.time.Instant

internal object CollectiblesActivityDetailsPreviewData {

    private const val ADDRESS = "5QwXk9vJ3yHbZr7NmT2pLcE8dFgA4sU6hR1oWiBn32b8"
    private val OCCURRED_AT = Instant.parse("2026-09-24T18:24:00Z")
    private val CARD = CollectibleActivityEvent.Card(year = "2000", serialNumber = "236", cardName = "Tom Brady")

    private val converter = CollectiblesActivityDetailsConverter(
        onCopyAddress = {},
        onCopyTxId = {},
        onExploreClick = {},
        onGetAssistanceClick = {},
    )

    val all: List<CollectiblesActivityDetailsUM> = listOf(
        CollectibleActivityEvent.PackPurchased(
            id = "purchased",
            occurredAt = OCCURRED_AT,
            txId = ADDRESS,
            txHash = ADDRESS,
            amount = BigDecimal("50"),
            machineName = "Pokemon 150",
        ),
        CollectibleActivityEvent.FundsAdded(
            id = "funds_added",
            occurredAt = OCCURRED_AT,
            txId = ADDRESS,
            txHash = ADDRESS,
            amount = BigDecimal("500"),
            fromAddress = ADDRESS,
        ),
        CollectibleActivityEvent.PackRefunded(
            id = "refunded",
            occurredAt = OCCURRED_AT,
            txId = ADDRESS,
            txHash = ADDRESS,
            amount = BigDecimal("50"),
            machineName = "Pokemon 150",
        ),
        CollectibleActivityEvent.NftReceived(
            id = "nft",
            occurredAt = OCCURRED_AT,
            txId = ADDRESS,
            txHash = ADDRESS,
            card = CARD,
            insuredValue = BigDecimal("56.32"),
        ),
    ).map { event -> converter.convert(event = event, isBalanceHidden = false) }
}