package com.tangem.features.earn.impl.entry

import com.tangem.features.earn.api.EarnEntry
import com.tangem.features.earn.api.EarnEntrySource
import com.tangem.features.earn.api.EarnEntryStart

internal fun EarnEntry.Source.toEarnEntrySource(): EarnEntrySource = when (this) {
    EarnEntry.Source.TokenPage -> EarnEntrySource.TokenPage
    EarnEntry.Source.Markets -> EarnEntrySource.Markets
    EarnEntry.Source.Deeplink -> EarnEntrySource.Deeplink
    EarnEntry.Source.EarnBanner -> EarnEntrySource.EarnBanner
    EarnEntry.Source.YieldSheet -> EarnEntrySource.YieldSheet
    EarnEntry.Source.ForYou -> EarnEntrySource.ForYou
}

internal fun EarnEntry.Start.toEarnEntryStart(): EarnEntryStart = when (this) {
    EarnEntry.Start.Auto -> EarnEntryStart.Auto
    is EarnEntry.Start.Picker -> EarnEntryStart.Picker(preselected = preselected)
    is EarnEntry.Start.Info -> EarnEntryStart.Info(productId = productId)
}