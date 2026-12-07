package com.tangem.features.moneyaccount.main.component

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId

interface MoneyAccountActivationComponent : ComposableBottomSheetComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val callback: ModelCallback,
        val currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
    )

    interface ModelCallback {
        fun onActivationDismiss()
    }

    interface Factory : ComponentFactory<Params, MoneyAccountActivationComponent>
}