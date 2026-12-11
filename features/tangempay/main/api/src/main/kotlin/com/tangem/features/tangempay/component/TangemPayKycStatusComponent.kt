package com.tangem.features.tangempay.component

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.wallet.UserWalletId

/**
 * The Tangem Pay KYC status sheet: verification in progress or rejected, with their actions (continue KYC,
 * contact support, cancel KYC). Host it in a slot of the host model and dismiss the slot in
 * [ModelCallback.onKycStatusClosed]: the component stays alive until the support email or the KYC cancellation it
 * started has finished.
 */
interface TangemPayKycStatusComponent : ComposableBottomSheetComponent {

    data class Params(
        val userWalletId: UserWalletId,
        val status: Status,
        val callback: ModelCallback,
    )

    sealed interface Status {
        data object InProgress : Status
        data class Rejected(val customerId: String) : Status
    }

    interface ModelCallback {
        /** The user asked to continue KYC; the host opens it so that its own back stack is kept or reset. */
        fun onContinueKycClick(userWalletId: UserWalletId, kycOrigin: KycOrigin)

        /** The sheet and everything it started are done. */
        fun onKycStatusClosed()
    }

    interface Factory : ComponentFactory<Params, TangemPayKycStatusComponent>
}