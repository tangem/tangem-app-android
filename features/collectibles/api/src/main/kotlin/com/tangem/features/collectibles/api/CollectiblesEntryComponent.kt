package com.tangem.features.collectibles.api

import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.models.wallet.UserWalletId

interface CollectiblesEntryComponent : ComposableContentComponent {

    data class Params(
        val start: Start,
        val source: CollectiblesEntrySource,
    )

    sealed interface Start {

        /** Collectibles of a wallet chosen before entering — see [CollectiblesFeatureEntry]. */
        data class ForWallet(val userWalletId: UserWalletId, val route: CollectiblesStartRoute) : Start

        /** The onboarding asks for the wallet — see [CollectiblesChooseWalletFeatureEntry]. */
        data object ChooseWallet : Start
    }

    interface Factory : ComponentFactory<Params, CollectiblesEntryComponent>
}