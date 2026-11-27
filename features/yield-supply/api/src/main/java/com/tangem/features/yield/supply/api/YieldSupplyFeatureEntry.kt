package com.tangem.features.yield.supply.api

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

data class YieldSupplyFeatureEntry(
    val userWalletId: UserWalletId,
    val cryptoCurrency: CryptoCurrency,
    val apy: String,
    val account: AccountKind = AccountKind.Portfolio,
    val source: AnalyticsParam.ScreensSources? = null,
) : FeatureEntry {

    /**
     * The kind of account the flow was opened from; its currencies are looked up and refreshed there only.
     * A wallet has a single Money account, so the kind identifies it without an id.
     */
    enum class AccountKind {
        Portfolio,
        Money,
        ;

        val isHeldOutsidePortfolio: Boolean
            get() = this == Money
    }
}