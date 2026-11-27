package com.tangem.features.collectibles.impl.activitylog.model.converter

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.common.formatter.CollectibleCardNameFormatter

internal val CollectibleActivityEvent.title: TextReference
    get() = resourceReference(
        when (this) {
            is CollectibleActivityEvent.FundsAdded -> R.string.common_add_funds
            is CollectibleActivityEvent.Withdrawn -> R.string.common_withdrawal
            is CollectibleActivityEvent.PackPurchased -> R.string.collectibles_activity_log_purchase_pack
            is CollectibleActivityEvent.PackRefunded -> R.string.collectibles_activity_log_refunded_pack
            is CollectibleActivityEvent.InstantBuyback -> R.string.collectibles_machine_detail_instant_buyback
            is CollectibleActivityEvent.ManualBuyback -> R.string.collectibles_activity_log_manual_buyback
            is CollectibleActivityEvent.NftReceived -> R.string.collectibles_activity_log_received_nft
        },
    )

internal val CollectibleActivityEvent.Card.title: String
    get() = CollectibleCardNameFormatter.title(year = year, serialNumber = serialNumber, cardName = cardName)