package com.tangem.features.tangempay.eligibility

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId

interface TangemPayWaitlistComponent : ComposableBottomSheetComponent {

    data class Params(
        val userWalletId: UserWalletId?,
        val products: List<TangemPayProduct>,
        val countryCode: String,
        val regionCode: String?,
        val onDismiss: () -> Unit,
        val onJoined: (() -> Unit)? = null,
    )

    interface Factory : ComponentFactory<Params, TangemPayWaitlistComponent>
}