package com.tangem.features.commonfeatures.impl.addtoportfolio.model

import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.ui.components.rows.model.BlockchainRowUM
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.domain.managetokens.model.rankedForDisplay
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.features.commonfeatures.impl.addtoportfolio.ChooseNetworkComponent
import com.tangem.features.commonfeatures.impl.addtoportfolio.converter.BlockchainRowUMConverter
import com.tangem.features.commonfeatures.impl.addtoportfolio.ui.state.ChooseNetworkUM
import com.tangem.features.managetokens.entity.toNetworkLabelUM
import com.tangem.features.managetokens.featuretoggles.ManageTokensFeatureToggles
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@ModelScoped
@Suppress("LongParameterList")
internal class ChooseNetworkModel @Inject constructor(
    paramsContainer: ParamsContainer,
    private val checkCurrencyUnsupportedDelegate: CheckCurrencyUnsupportedDelegate,
    override val dispatchers: CoroutineDispatcherProvider,
    manageTokensFeatureToggles: ManageTokensFeatureToggles,
) : Model() {

    private val params = paramsContainer.require<ChooseNetworkComponent.Params>()
    private val isNetworksRankingEnabled = manageTokensFeatureToggles.isNetworksRankingRedesignEnabled

    val uiState: StateFlow<ChooseNetworkUM> = MutableStateFlow(buildUI())

    private fun buildUI(): ChooseNetworkUM {
        val allAvailable = params.selectedPortfolio.account.availableNetworks
        val alreadyAdded = allAvailable
            .subtract(params.selectedPortfolio.account.availableToAddNetworks)
        val converter = BlockchainRowUMConverter(
            alreadyAddedNetworks = alreadyAdded.mapTo(mutableSetOf()) { it.networkId },
        )
        val displayedNetworks = if (isNetworksRankingEnabled) {
            allAvailable.toList().rankedForDisplay { it.toNetworkRank() }
        } else {
            allAvailable.toList()
        }
        val networks = converter.convertList(displayedNetworks.map { it to true })
        return ChooseNetworkUM(
            networks = networks.toPersistentList(),
            rows = if (isNetworksRankingEnabled) displayedNetworks.toRows(networks) else persistentListOf(),
            onNetworkClick = onNetworkClick@{ row ->
                val network = allAvailable
                    .find { it.networkId == row.id }
                    ?: return@onNetworkClick
                checkNetwork(row, network)
            },
        )
    }

    private fun checkNetwork(row: BlockchainRowUM, network: TokenMarketInfo.Network) = modelScope.launch {
        val selectedWalletId = params.selectedPortfolio.userWallet.walletId
        val unsupportedState = checkCurrencyUnsupportedDelegate.checkCurrencyUnsupportedState(
            userWalletId = selectedWalletId,
            rawNetworkId = row.id,
            isMainNetwork = row.isMainNetwork,
        )
        if (unsupportedState == null) {
            params.callbacks.onNetworkSelected(network)
        }
    }

    private fun List<TokenMarketInfo.Network>.toRows(
        rows: List<BlockchainRowUM>,
    ): ImmutableList<ChooseNetworkUM.NetworkRowUM> {
        val selectedNetworkId = params.selectedNetworkId
        return zip(rows) { network, row ->
            ChooseNetworkUM.NetworkRowUM(
                network = row,
                label = network.toNetworkRank().toNetworkLabelUM(networkId = network.networkId),
                isChecked = network.networkId == selectedNetworkId,
            )
        }.toPersistentList()
    }
}

private fun TokenMarketInfo.Network.toNetworkRank(): NetworkRank = NetworkRank.of(
    isFeatured = isFeatured,
    isPopular = isPopular,
    isMainNetwork = contractAddress == null,
    isL2Network = BlockchainUtils.isL2Network(networkId = networkId),
)