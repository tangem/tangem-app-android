package com.tangem.features.jointaccount.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.models.currency.CryptoCurrency

/** Joint account events that screens outside the feature send. */
interface ExternalJointAccountAnalyticsEvents {

    /** The "Coming soon" popup for an action joint accounts do not support yet. */
    fun fakedoorPopupDisplayed(
        source: FakedoorSource,
        action: FakedoorAction,
        currency: CryptoCurrency? = null,
    ): AnalyticsEvent

    enum class FakedoorSource { WalletConnect, Transfer, MainScreenSwap }

    enum class FakedoorAction { Connect, Swap, SwapAndSend, Sell }
}