package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.tangempay.TangemPayAnalyticsEvents
import com.tangem.domain.tangempay.model.BankCredentials

internal class TangemPayBankTransferOnrampDetailsAnalytics(
    private val analytics: AnalyticsEventHandler,
) : BankDetailsAnalytics {

    override fun onDetailsShown(credentials: BankCredentials) {
        analytics.send(TangemPayAnalyticsEvents.VaBankingDetailsShowed())
    }

    override fun onDetailsLoaded(credentials: List<BankCredentials>) = Unit

    override fun onLoadFailed() {
        analytics.send(TangemPayAnalyticsEvents.VaDetailsErrorShowed())
    }

    override fun onRetryClicked() = Unit

    override fun onFieldCopied(field: RequisiteField, credentials: BankCredentials) {
        analytics.send(TangemPayAnalyticsEvents.VaCopyFieldClicked(field.label))
    }

    override fun onShareClicked(credentials: BankCredentials) {
        analytics.send(TangemPayAnalyticsEvents.VaShareDetailsButtonClicked())
    }
}