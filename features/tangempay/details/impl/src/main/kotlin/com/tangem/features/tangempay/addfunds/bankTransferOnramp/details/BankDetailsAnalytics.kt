package com.tangem.features.tangempay.addfunds.bankTransferOnramp.details

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.moneyaccount.MoneyAccountFeatureToggles
import com.tangem.domain.tangempay.model.BankCredentials

internal interface BankDetailsAnalytics {
    fun onDetailsShown(credentials: BankCredentials)
    fun onDetailsLoaded(credentials: List<BankCredentials>)
    fun onLoadFailed()
    fun onRetryClicked()
    fun onFieldCopied(field: RequisiteField, credentials: BankCredentials)
    fun onShareClicked(credentials: BankCredentials)
}

internal fun TangemPayProduct.toBankDetailsAnalytics(
    analytics: AnalyticsEventHandler,
    moneyAccountFeatureToggles: MoneyAccountFeatureToggles,
): BankDetailsAnalytics = when (this) {
    TangemPayProduct.BANKING_ACCOUNT,
    TangemPayProduct.BANKING_ACCOUNT_EUR,
    -> MoneyAccountBankDetailsAnalytics(
        analytics = analytics,
        moneyAccountFeatureToggles = moneyAccountFeatureToggles,
    )
    TangemPayProduct.PAYMENT_ACCOUNT -> TangemPayBankTransferOnrampDetailsAnalytics(analytics = analytics)
}