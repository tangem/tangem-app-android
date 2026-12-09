package com.tangem.features.tangempay.components

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.flow.Flow

/**
 * Banners of the EUR account's withdrawals that are not finished yet. Draws nothing, including the modifier's
 * paddings, while there is no banner, so the host can give it its spacing without leaving a gap.
 */
interface TangemPayPendingWithdrawalsComponent : ComposableContentComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val productInstanceId: String,
        val refreshRequests: Flow<Unit>,
        val callback: ModelCallback,
    )

    interface ModelCallback {

        /** The withdrawal waits only for the user to confirm the transfer: open its confirmation. */
        fun onConfirmTransferClick(orderId: String)

        fun onRejectedTransferClick(orderId: String)
    }

    interface Factory : ComponentFactory<Params, TangemPayPendingWithdrawalsComponent>
}