package com.tangem.features.hotwallet

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.navigation.FeatureEntry
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId

interface UpdateAccessCodeComponent : ComposableContentComponent {
    data class Params(
        val userWalletId: UserWalletId,
        val source: String,
        val nextScreen: FeatureEntry? = null,
        val shouldShowBackButton: Boolean = true,
        val canSkip: Boolean = false,
    )
    interface Factory : ComponentFactory<Params, UpdateAccessCodeComponent>
}