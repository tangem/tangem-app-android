package com.tangem.features.commonfeatures.impl.addtoportfolio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.features.commonfeatures.api.addtoportfolio.SelectedPortfolio
import com.tangem.features.commonfeatures.impl.addtoportfolio.model.ChooseNetworkModel
import com.tangem.features.commonfeatures.impl.addtoportfolio.ui.ChooseNetworkContent
import com.tangem.features.commonfeatures.impl.addtoportfolio.ui.ChooseNetworkContentDs
import com.tangem.features.managetokens.featuretoggles.ManageTokensFeatureToggles
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

internal class ChooseNetworkComponent @AssistedInject constructor(
    @Assisted context: AppComponentContext,
    @Assisted private val params: Params,
    manageTokensFeatureToggles: ManageTokensFeatureToggles,
) : AppComponentContext by context, ComposableContentComponent {

    private val model: ChooseNetworkModel = getOrCreateModel(params)
    private val isRedesignEnabled = manageTokensFeatureToggles.isNetworksRankingRedesignEnabled

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.uiState.collectAsStateWithLifecycle()
        if (isRedesignEnabled) {
            ChooseNetworkContentDs(state = state, modifier = modifier)
        } else {
            ChooseNetworkContent(state)
        }
    }

    /**
     * @property selectedNetworkId the network already picked for the token, when the picker is reopened to change it
     */
    data class Params(
        val selectedPortfolio: SelectedPortfolio,
        val callbacks: Callbacks,
        val selectedNetworkId: String? = null,
    )

    interface Callbacks {
        fun onNetworkSelected(network: TokenMarketInfo.Network)
    }

    @AssistedFactory
    interface Factory : ComponentFactory<Params, ChooseNetworkComponent> {
        override fun create(context: AppComponentContext, params: Params): ChooseNetworkComponent
    }
}