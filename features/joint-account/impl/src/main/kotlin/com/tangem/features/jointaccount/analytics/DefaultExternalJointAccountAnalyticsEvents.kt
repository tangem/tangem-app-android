package com.tangem.features.jointaccount.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorAction
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorSource
import javax.inject.Inject

internal class DefaultExternalJointAccountAnalyticsEvents @Inject constructor() : ExternalJointAccountAnalyticsEvents {

    override fun fakedoorPopupDisplayed(
        source: FakedoorSource,
        action: FakedoorAction,
        currency: CryptoCurrency?,
    ): AnalyticsEvent = JointAccountFakedoorAnalyticsEvent(
        source = source,
        action = action,
        blockchain = currency?.network?.name,
        token = currency?.symbol,
    )
}