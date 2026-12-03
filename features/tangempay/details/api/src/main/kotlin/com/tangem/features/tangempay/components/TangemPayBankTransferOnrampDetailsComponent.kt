package com.tangem.features.tangempay.components

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.utils.annotations.RemoveWithToggle

interface TangemPayBankTransferOnrampDetailsComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val product: TangemPayProduct,
        @RemoveWithToggle(toggleName = "AND_19752_BANK_DETAILS_SCREEN_LOADING_ENABLED")
        val preloadedCredentials: List<BankCredentials>? = null,
    )

    interface Factory : ComponentFactory<Params, TangemPayBankTransferOnrampDetailsComponent>
}