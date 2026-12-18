package com.tangem.features.jointaccount.creation

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.jointaccount.JointAccountFeatureEntry

interface JointAccountCreationComponent : ComposableContentComponent {

    /** [userWalletId] is null when the caller can't tell which wallet: the flow asks after its intro. */
    data class Params(
        val userWalletId: UserWalletId?,
        val source: JointAccountFeatureEntry.JointAccountCreation.Source,
        val isShortFlow: Boolean = false,
    )

    interface Factory : ComponentFactory<Params, JointAccountCreationComponent>
}