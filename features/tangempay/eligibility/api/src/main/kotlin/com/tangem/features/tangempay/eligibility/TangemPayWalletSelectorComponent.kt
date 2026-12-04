package com.tangem.features.tangempay.eligibility

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.wallet.UserWalletId

interface TangemPayWalletSelectorComponent : ComposableBottomSheetComponent {

    /**
     * @property walletsIds wallets that can take a card; every other multi-currency wallet except
     * [addedWalletsIds] is listed disabled
     * @property addedWalletsIds wallets that already have Tangem Pay, marked "Added" and reported through
     * [Listener.onAddedWalletSelected]
     */
    data class Params(
        val listener: Listener,
        val walletsIds: List<UserWalletId>,
        val addedWalletsIds: Set<UserWalletId> = emptySet(),
    )

    interface Listener {
        fun onWalletSelected(userWalletId: UserWalletId)
        fun onAddedWalletSelected(userWalletId: UserWalletId)
        fun onWalletSelectorDismiss()
    }

    interface Factory : ComponentFactory<Params, TangemPayWalletSelectorComponent>
}