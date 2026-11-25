package com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.transformers

import com.tangem.common.ui.extensions.iconResId
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.domain.managetokens.model.rank
import com.tangem.domain.express.models.ExpressRateType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrency.ID.Companion.MAIN_NETWORK_L2_TYPE_NAME
import com.tangem.domain.models.currency.CryptoCurrency.ID.Companion.MAIN_NETWORK_TYPE_NAME
import com.tangem.domain.models.network.Network
import com.tangem.domain.swap.models.SwapCryptoCurrency
import com.tangem.domain.swap.models.SwapCurrencies
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseNetworkUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseTokenNetworkContentUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseTokenNetworkUM
import com.tangem.features.managetokens.entity.toNetworkLabelUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory.getErrorMessage
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory.getErrorModal
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory.getSwapAvailableMessage
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory.getSwapAvailableModal
import com.tangem.lib.crypto.BlockchainUtils
import com.tangem.utils.transformer.Transformer
import kotlinx.collections.immutable.toPersistentList

@Suppress("LongParameterList")
internal class SwapChooseContentStateTransformer(
    private val pairs: SwapCurrencies,
    private val tokenName: String,
    private val sourceNetworks: List<SourceNetwork>,
    private val isNetworksRankingEnabled: Boolean,
    private val onNetworkClick: (SwapCurrencies, CryptoCurrency) -> Unit,
    private val onDismiss: () -> Unit,
    private val onSwapClick: (CryptoCurrency) -> Unit,
) : Transformer<SwapChooseTokenNetworkUM> {
    override fun transform(prevState: SwapChooseTokenNetworkUM): SwapChooseTokenNetworkUM {
        val swapNetworks = displayedCurrencies().map { availableCurrency ->
            val cryptoCurrency = availableCurrency.currencyStatus.currency
            val network = cryptoCurrency.network

            val isMain = cryptoCurrency is CryptoCurrency.Coin
            val isL2Network = BlockchainUtils.isL2Network(networkId = network.rawId)
            val subtitle = when {
                isL2Network -> MAIN_NETWORK_L2_TYPE_NAME
                isMain -> MAIN_NETWORK_TYPE_NAME
                network.standardType !is Network.StandardType.Unspecified -> network.standardType.name
                else -> ""
            }

            SwapChooseNetworkUM(
                title = stringReference(network.name),
                subtitle = stringReference(subtitle),
                iconResId = network.iconResId,
                isMainNetwork = isMain,
                hasFixedRate = availableCurrency.providers.any { provider ->
                    provider.rateTypes.any { rateType ->
                        rateType == ExpressRateType.Fixed
                    }
                },
                onNetworkClick = { onNetworkClick(pairs, availableCurrency.currencyStatus.currency) },
                label = availableCurrency.networkRank().toNetworkLabelUM(networkId = network.rawId),
            )
        }.toPersistentList()

        return prevState.copy(
            bottomSheetConfig = prevState.bottomSheetConfig.copy(
                content = when {
                    swapNetworks.isNotEmpty() -> SwapChooseTokenNetworkContentUM.Content(
                        swapNetworks = swapNetworks,
                        messageContent = getErrorMessage(
                            tokenName = tokenName,
                            onDismiss = onDismiss,
                        ),
                    )
                    // No networks for Send with Swap, but the pair is available in the regular Swap flow
                    pairs.fromGroup.availableForSwap.isNotEmpty() -> {
                        val firstAvailableForSwap = pairs.fromGroup.availableForSwap.first()
                        val swapTargetCurrency = firstAvailableForSwap.currencyStatus.currency
                        SwapChooseTokenNetworkContentUM.SwapAvailable(
                            messageContent = getSwapAvailableMessage(
                                tokenName = tokenName,
                                onSwapClick = { onSwapClick(swapTargetCurrency) },
                            ),
                            messageModal = getSwapAvailableModal(
                                tokenName = tokenName,
                                onSwapClick = { onSwapClick(swapTargetCurrency) },
                            ),
                        )
                    }
                    else -> SwapChooseTokenNetworkContentUM.Error(
                        messageContent = getErrorMessage(
                            tokenName = tokenName,
                            onDismiss = onDismiss,
                        ),
                        messageModal = getErrorModal(tokenName = tokenName, onDismiss = onDismiss),
                    )
                },
            ),
        )
    }

    /** Ties follow the token's /v1/coins order, not express order; networks the token doesn't list go last in their rank */
    private fun displayedCurrencies(): List<SwapCryptoCurrency> {
        val available = pairs.fromGroup.available
        if (!isNetworksRankingEnabled) return available

        return available.sortedWith(
            compareBy<SwapCryptoCurrency> { it.networkRank() }.thenBy { it.coinsListPosition() },
        )
    }

    private fun SwapCryptoCurrency.networkRank(): NetworkRank {
        val currency = currencyStatus.currency
        return currency.network.toSwapNetworkRank(
            isMainNetwork = currency is CryptoCurrency.Coin,
            isL2Network = BlockchainUtils.isL2Network(networkId = currency.network.rawId),
            sourceNetworks = sourceNetworks,
        )
    }

    private fun SwapCryptoCurrency.coinsListPosition(): Int {
        val rawId = currencyStatus.currency.network.rawId
        return sourceNetworks.indexOfFirst { it.network.rawId == rawId }.takeIf { it >= 0 } ?: Int.MAX_VALUE
    }
}

/** The token's own rank for this network when it lists it; otherwise the rank of the network type alone */
internal fun Network.toSwapNetworkRank(
    isMainNetwork: Boolean,
    isL2Network: Boolean,
    sourceNetworks: List<SourceNetwork>,
): NetworkRank = sourceNetworks.firstOrNull { it.network.rawId == rawId }?.rank
    ?: NetworkRank.of(
        isFeatured = false,
        isPopular = false,
        isMainNetwork = isMainNetwork,
        isL2Network = isL2Network,
    )