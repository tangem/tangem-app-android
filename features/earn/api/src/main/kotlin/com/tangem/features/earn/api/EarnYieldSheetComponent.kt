package com.tangem.features.earn.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

/** The Earn products of a currency, the active ones and those still offered, each leading to its own screen */
interface EarnYieldSheetComponent : ComposableBottomSheetComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
        val callback: ModelCallback,
    )

    interface ModelCallback {

        fun onDismiss()
    }

    interface Factory : ComponentFactory<Params, EarnYieldSheetComponent>
}