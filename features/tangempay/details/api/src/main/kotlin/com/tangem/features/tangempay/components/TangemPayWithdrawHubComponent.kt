package com.tangem.features.tangempay.components

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.features.tangempay.withdraw.bank.BankWithdrawSourceAccount

interface TangemPayWithdrawHubComponent : ComposableContentComponent {

    /**
     * @param resumeOrderId Payout order waiting for its transfer: the hub reopens its confirmation with the recipient
     *   and the amount this device kept for it, as soon as the bank options are ready.
     */
    data class Params(
        val sourceAccount: BankWithdrawSourceAccount,
        val resumeOrderId: String? = null,
        val rejectedOrderId: String? = null,
    )

    interface Factory : ComponentFactory<Params, TangemPayWithdrawHubComponent>
}