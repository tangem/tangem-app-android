package com.tangem.features.allservices.impl.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import javax.inject.Inject

internal class AllServicesAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val signInAnalyticsEvents: ExternalSignInAnalyticsEvents,
) {

    fun catalogOpened() {
        analyticsEventHandler.send(AllServicesAnalyticsEvent.CatalogOpened())
    }

    fun itemClicked(item: AllServicesAnalyticsEvent.Item) {
        analyticsEventHandler.send(AllServicesAnalyticsEvent.ItemClicked(item))
    }

    fun buyTangemClicked() {
        analyticsEventHandler.send(AllServicesAnalyticsEvent.BuyTangemClicked())
    }

    /** The Add wallet sheet is shared, so its opener reports where it was opened from. */
    fun addWalletClicked() {
        analyticsEventHandler.send(signInAnalyticsEvents.buttonAddWallet(AnalyticsParam.ScreensSources.AllServices))
    }
}