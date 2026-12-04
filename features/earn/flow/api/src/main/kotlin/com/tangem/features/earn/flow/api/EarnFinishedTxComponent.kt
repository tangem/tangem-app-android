package com.tangem.features.earn.flow.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.earn.product.api.session.EarnFlowExit

/** An operation no product can show finishes the screen with [EarnFlowExit.Done] right away. */
interface EarnFinishedTxComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val currency: CryptoCurrency,
        val transactionId: String,
        val callback: ModelCallback,
    )

    interface ModelCallback {

        fun onFinished(exit: EarnFlowExit)
    }

    interface Factory : ComponentFactory<Params, EarnFinishedTxComponent>
}