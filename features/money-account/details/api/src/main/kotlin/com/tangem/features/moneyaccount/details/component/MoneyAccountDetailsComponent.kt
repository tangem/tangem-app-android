package com.tangem.features.moneyaccount.details.component

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId

interface MoneyAccountDetailsComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val isOpenedFromKycPush: Boolean = false,
        val currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    )

    interface Factory : ComponentFactory<Params, MoneyAccountDetailsComponent>
}