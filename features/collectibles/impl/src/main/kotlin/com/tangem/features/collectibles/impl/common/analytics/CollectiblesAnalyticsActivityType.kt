package com.tangem.features.collectibles.impl.common.analytics

import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ActivityType

internal fun CollectibleActivityEvent.toAnalyticsType(): ActivityType = when (this) {
    is CollectibleActivityEvent.FundsAdded -> ActivityType.AddFunds
    is CollectibleActivityEvent.Withdrawn -> ActivityType.Withdrawal
    is CollectibleActivityEvent.PackPurchased -> ActivityType.PurchasePack
    is CollectibleActivityEvent.PackRefunded -> ActivityType.PackRefund
    is CollectibleActivityEvent.InstantBuyback -> ActivityType.InstantBuyback
    is CollectibleActivityEvent.ManualBuyback -> ActivityType.ManualBuyback
    is CollectibleActivityEvent.NftReceived -> ActivityType.NftReceived
}