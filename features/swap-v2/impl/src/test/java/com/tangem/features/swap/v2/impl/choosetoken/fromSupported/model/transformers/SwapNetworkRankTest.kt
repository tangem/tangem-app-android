package com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.transformers

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapNetworkRankTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap network WHEN toSwapNetworkRank THEN takes the token's own rank or the network type`(
        model: RankModel,
    ) {
        // Act
        val actual = model.network.toSwapNetworkRank(
            isMainNetwork = model.isMainNetwork,
            isL2Network = model.isL2Network,
            sourceNetworks = model.sourceNetworks,
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        RankModel(
            network = createNetwork(),
            sourceNetworks = listOf(createSource(isFeatured = true)),
            expected = NetworkRank.FEATURED,
        ),
        RankModel(network = createNetwork(), isMainNetwork = true, expected = NetworkRank.MAIN),
        RankModel(network = createNetwork(), isMainNetwork = true, isL2Network = true, expected = NetworkRank.MAIN_L2),
        RankModel(
            network = createNetwork(),
            sourceNetworks = listOf(createSource(rawId = "tron", isFeatured = true)),
            expected = NetworkRank.OTHER,
        ),
    )

    data class RankModel(
        val network: Network,
        val isMainNetwork: Boolean = false,
        val isL2Network: Boolean = false,
        val sourceNetworks: List<SourceNetwork> = emptyList(),
        val expected: NetworkRank,
    )

    private fun createSource(
        rawId: String = "ethereum",
        isFeatured: Boolean = false,
    ) = SourceNetwork.Default(
        network = createNetwork(rawId = rawId),
        decimals = 6,
        contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
        isFeatured = isFeatured,
        isPopular = false,
    )

    private fun createNetwork(rawId: String = "ethereum"): Network {
        val derivationPath = Network.DerivationPath.None
        return Network(
            id = Network.ID(value = rawId, derivationPath = derivationPath),
            name = "Ethereum",
            currencySymbol = "ETH",
            derivationPath = derivationPath,
            isTestnet = false,
            standardType = Network.StandardType.Unspecified(name = ""),
            hasFiatFeeRate = false,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )
    }
}