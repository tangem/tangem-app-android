package com.tangem.features.polymarket.api

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

/**
 * @property welcomeFirstSource set to open the feature on its Welcome screen before any wallet is chosen: the
 *  wallet is picked there, and a wallet that already has an account goes straight to it. The value is reported
 *  as the `Source` of the screen-opened event. [userWalletId] is not read in this mode.
 */
data class PolymarketFeatureEntry(
    val userWalletId: UserWalletId? = null,
    val entrySource: PolymarketEntrySource = PolymarketEntrySource.OTHER,
    val welcomeFirstSource: AnalyticsParam.ScreensSources? = null,
) : FeatureEntry