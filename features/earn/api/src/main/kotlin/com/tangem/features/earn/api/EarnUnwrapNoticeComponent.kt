package com.tangem.features.earn.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId

/** Offers to unwrap the wrapped coin an Earn product left in the wallet; draws nothing when there is none */
interface EarnUnwrapNoticeComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val cryptoCurrency: CryptoCurrency,
    )

    interface Factory : ComponentFactory<Params, EarnUnwrapNoticeComponent>
}