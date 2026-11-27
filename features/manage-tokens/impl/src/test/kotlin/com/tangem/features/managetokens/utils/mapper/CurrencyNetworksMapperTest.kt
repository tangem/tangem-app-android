package com.tangem.features.managetokens.utils.mapper

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.models.network.Network
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.features.managetokens.entity.item.CurrencyItemUM.Basic.NetworksUM
import com.tangem.features.managetokens.impl.R
import com.tangem.features.managetokens.utils.list.CurrencyUpdates
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CurrencyNetworksMapperTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source network WHEN mapped to UI model THEN label matches the network rank and standard`(
        model: LabelModel,
    ) {
        // Act
        val actual = model.sourceNetwork.toCurrencyNetworkModel(
            isSelected = true,
            isEditable = true,
            onSelectedStateChange = { _, _ -> },
            onLongTap = {},
        )

        // Assert
        assertThat(actual.label).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        LabelModel(sourceNetwork = createDefault(isFeatured = true), expected = featuredBadge),
        LabelModel(sourceNetwork = createDefault(isPopular = true), expected = popularBadge),
        LabelModel(sourceNetwork = createMain(isL2Network = false), expected = mainBadge),
        LabelModel(sourceNetwork = createMain(isL2Network = true), expected = mainL2Badge),
        LabelModel(sourceNetwork = createDefault(), expected = NetworkLabelUM.Text("ERC20")),
        LabelModel(sourceNetwork = createDefault(rawId = "the-open-network"), expected = NetworkLabelUM.Text("TON")),
        LabelModel(sourceNetwork = createDefault(rawId = "arbitrum-one"), expected = null),
    )

    data class LabelModel(val sourceNetwork: SourceNetwork, val expected: NetworkLabelUM?)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ToUiNetworksModel {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN expanded token WHEN mapped THEN networks are ordered by rank only when ranking is enabled`(
            model: OrderModel,
        ) {
            // Arrange
            val token = createToken(availableNetworks = model.availableNetworks)

            // Act
            val actual = token.mapNetworks(isNetworksRankingEnabled = model.isNetworksRankingEnabled)

            // Assert
            val networks = (actual as NetworksUM.Expanded).networks
            assertThat(networks.map { it.network.rawId }).containsExactlyElementsIn(model.expectedOrder).inOrder()
        }

        @Test
        fun `GIVEN collapsed token WHEN mapped with ranking enabled THEN networks stay collapsed`() {
            // Arrange
            val token = createToken(availableNetworks = rankedMix)

            // Act
            val actual = token.mapNetworks(isNetworksRankingEnabled = true, isExpanded = false)

            // Assert
            assertThat(actual).isEqualTo(NetworksUM.Collapsed)
        }

        private fun provideTestModels() = listOf(
            OrderModel(
                availableNetworks = rankedMix,
                isNetworksRankingEnabled = true,
                expectedOrder = listOf(SOLANA, BSC, ETHEREUM, ARBITRUM, TRON, POLYGON),
            ),
            OrderModel(
                availableNetworks = rankedMix,
                isNetworksRankingEnabled = false,
                expectedOrder = listOf(TRON, ARBITRUM, BSC, ETHEREUM, SOLANA, POLYGON),
            ),
            OrderModel(
                availableNetworks = listOf(
                    createDefault(rawId = TRON),
                    createMain(rawId = ARBITRUM, isL2Network = true),
                    createMain(rawId = ETHEREUM),
                    createDefault(rawId = POLYGON),
                ),
                isNetworksRankingEnabled = true,
                expectedOrder = listOf(ETHEREUM, ARBITRUM, TRON, POLYGON),
            ),
        )

        private fun ManagedCryptoCurrency.Token.mapNetworks(
            isNetworksRankingEnabled: Boolean,
            isExpanded: Boolean = true,
        ) = toUiNetworksModel(
            isExpanded = isExpanded,
            isItemsEditable = true,
            isNetworksRankingEnabled = isNetworksRankingEnabled,
            updates = CurrencyUpdates(),
            onSelectedStateChange = { _, _ -> },
            onLongTap = {},
        )
    }

    data class OrderModel(
        val availableNetworks: List<SourceNetwork>,
        val isNetworksRankingEnabled: Boolean,
        val expectedOrder: List<String>,
    )

    /** Backend (liquidity) order */
    private val rankedMix
        get() = listOf(
            createDefault(rawId = TRON),
            createMain(rawId = ARBITRUM, isL2Network = true),
            createDefault(rawId = BSC, isPopular = true),
            createMain(rawId = ETHEREUM),
            createDefault(rawId = SOLANA, isFeatured = true),
            createDefault(rawId = POLYGON),
        )

    private fun createToken(availableNetworks: List<SourceNetwork>) = ManagedCryptoCurrency.Token(
        id = ManagedCryptoCurrency.ID("tether"),
        name = "Tether",
        symbol = "USDT",
        iconUrl = "",
        availableNetworks = availableNetworks,
        addedIn = emptySet(),
    )

    private val featuredBadge = createBadge(R.string.manage_tokens_network_featured_tag, TangemBadge.Status.Warning)
    private val popularBadge = createBadge(R.string.manage_tokens_network_popular_tag, TangemBadge.Status.Violet)
    private val mainBadge = createBadge(R.string.manage_tokens_network_main_tag, TangemBadge.Status.Info)
    private val mainL2Badge = createBadge(R.string.manage_tokens_network_main_l2_tag, TangemBadge.Status.Info)

    private fun createBadge(textRes: Int, status: TangemBadge.Status) = NetworkLabelUM.Badge(
        TangemBadgeUM(text = resourceReference(textRes), status = status, size = TangemBadge.Size.X4),
    )

    private fun createDefault(
        rawId: String = "ethereum",
        isFeatured: Boolean = false,
        isPopular: Boolean = false,
    ) = SourceNetwork.Default(
        network = createNetwork(rawId = rawId),
        decimals = 6,
        contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
        isFeatured = isFeatured,
        isPopular = isPopular,
    )

    private fun createMain(rawId: String = ETHEREUM, isL2Network: Boolean = false) = SourceNetwork.Main(
        network = createNetwork(rawId = rawId),
        decimals = 18,
        isL2Network = isL2Network,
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

    private companion object {
        const val ETHEREUM = "ethereum"
        const val ARBITRUM = "arbitrum-one"
        const val BSC = "binance-smart-chain"
        const val TRON = "tron"
        const val SOLANA = "solana"
        const val POLYGON = "polygon-pos"
    }
}