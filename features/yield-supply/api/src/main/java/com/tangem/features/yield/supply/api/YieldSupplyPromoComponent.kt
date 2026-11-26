package com.tangem.features.yield.supply.api

import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

interface YieldSupplyPromoComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val apy: String,
        val account: AccountKind,
        val isPromoEnabled: Boolean = false,
        val source: AnalyticsParam.ScreensSources? = null,
    )

    interface Factory : ComponentFactory<Params, YieldSupplyPromoComponent>
}