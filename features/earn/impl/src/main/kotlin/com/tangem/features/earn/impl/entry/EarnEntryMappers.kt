package com.tangem.features.earn.impl.entry

import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.api.EarnEntrySource
import com.tangem.features.earn.api.EarnEntryStart

internal fun EarnFeatureEntry.Source.toEarnEntrySource(): EarnEntrySource = when (this) {
    EarnFeatureEntry.Source.TokenPage -> EarnEntrySource.TokenPage
    EarnFeatureEntry.Source.Markets -> EarnEntrySource.Markets
    EarnFeatureEntry.Source.Deeplink -> EarnEntrySource.Deeplink
    EarnFeatureEntry.Source.EarnBanner -> EarnEntrySource.EarnBanner
    EarnFeatureEntry.Source.YieldSheet -> EarnEntrySource.YieldSheet
    EarnFeatureEntry.Source.ForYou -> EarnEntrySource.ForYou
}

internal fun EarnFeatureEntry.Start.toEarnEntryStart(): EarnEntryStart = when (this) {
    EarnFeatureEntry.Start.Auto -> EarnEntryStart.Auto
    is EarnFeatureEntry.Start.Picker -> EarnEntryStart.Picker(preselected = preselected)
    is EarnFeatureEntry.Start.Info -> EarnEntryStart.Info(productId = productId)
    is EarnFeatureEntry.Start.Product -> EarnEntryStart.Product(productId = productId)
    is EarnFeatureEntry.Start.Flow -> EarnEntryStart.Flow(productId = productId, actionId = actionId)
    is EarnFeatureEntry.Start.FinishedTx -> EarnEntryStart.FinishedTx(transactionId = transactionId)
}