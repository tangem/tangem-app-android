package com.tangem.features.yield.supply.api

import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry.AccountKind
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

interface YieldSupplyComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val shouldHandleNavigation: Boolean? = null,
        val account: AccountKind = AccountKind.Portfolio,
    )

    interface Factory : ComponentFactory<Params, YieldSupplyComponent>
}