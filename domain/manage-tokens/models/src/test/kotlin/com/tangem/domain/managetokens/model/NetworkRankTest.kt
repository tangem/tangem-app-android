package com.tangem.domain.managetokens.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.models.network.Network
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class NetworkRankTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Of {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN network flags WHEN of THEN returns the rank of the highest group`(model: OfModel) {
            // Act
            val actual = NetworkRank.of(
                isFeatured = model.isFeatured,
                isPopular = model.isPopular,
                isMainNetwork = model.isMainNetwork,
                isL2Network = model.isL2Network,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            OfModel(isFeatured = true, expected = NetworkRank.FEATURED),
            OfModel(isFeatured = true, isPopular = true, isMainNetwork = true, expected = NetworkRank.FEATURED),
            OfModel(isPopular = true, expected = NetworkRank.POPULAR),
            OfModel(isPopular = true, isMainNetwork = true, isL2Network = true, expected = NetworkRank.POPULAR),
            OfModel(isMainNetwork = true, expected = NetworkRank.MAIN),
            OfModel(isMainNetwork = true, isL2Network = true, expected = NetworkRank.MAIN_L2),
            OfModel(expected = NetworkRank.OTHER),
        )
    }

    @Nested
    inner class RankedForDisplay {

        @Test
        fun `GIVEN networks of every rank WHEN rankedForDisplay THEN groups follow the rank order and keep the incoming order inside`() {
            // Arrange
            val networks = listOf(
                RankedItem(id = "other-1", rank = NetworkRank.OTHER),
                RankedItem(id = "main-l2", rank = NetworkRank.MAIN_L2),
                RankedItem(id = "popular-1", rank = NetworkRank.POPULAR),
                RankedItem(id = "featured", rank = NetworkRank.FEATURED),
                RankedItem(id = "other-2", rank = NetworkRank.OTHER),
                RankedItem(id = "main", rank = NetworkRank.MAIN),
                RankedItem(id = "popular-2", rank = NetworkRank.POPULAR),
            )

            // Act
            val actual = networks.rankedForDisplay { it.rank }.map(RankedItem::id)

            // Assert
            assertThat(actual).containsExactly(
                "featured",
                "popular-1",
                "popular-2",
                "main",
                "main-l2",
                "other-1",
                "other-2",
            ).inOrder()
        }

        @Test
        fun `GIVEN no featured or popular networks WHEN rankedForDisplay THEN main and main L2 go first and the rest keep the incoming order`() {
            // Arrange
            val networks = listOf(
                RankedItem(id = "tron", rank = NetworkRank.OTHER),
                RankedItem(id = "solana", rank = NetworkRank.OTHER),
                RankedItem(id = "arbitrum", rank = NetworkRank.MAIN_L2),
                RankedItem(id = "ethereum", rank = NetworkRank.MAIN),
                RankedItem(id = "ton", rank = NetworkRank.OTHER),
            )

            // Act
            val actual = networks.rankedForDisplay { it.rank }.map(RankedItem::id)

            // Assert
            assertThat(actual).containsExactly("ethereum", "arbitrum", "tron", "solana", "ton").inOrder()
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class SourceNetworkRank {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN source network WHEN rank THEN maps its type and flags`(model: SourceNetworkModel) {
            // Act
            val actual = model.network.rank

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SourceNetworkModel(network = main(), expected = NetworkRank.MAIN),
            SourceNetworkModel(network = main(isL2Network = true), expected = NetworkRank.MAIN_L2),
            SourceNetworkModel(network = token(), expected = NetworkRank.OTHER),
            SourceNetworkModel(network = token(isFeatured = true), expected = NetworkRank.FEATURED),
            SourceNetworkModel(network = token(isPopular = true), expected = NetworkRank.POPULAR),
            SourceNetworkModel(network = main(isL2Network = true, isPopular = true), expected = NetworkRank.POPULAR),
        )

        private fun main(isL2Network: Boolean = false, isPopular: Boolean = false) = SourceNetwork.Main(
            network = createNetwork(),
            decimals = 18,
            isL2Network = isL2Network,
            isPopular = isPopular,
        )

        private fun token(isFeatured: Boolean = false, isPopular: Boolean = false) = SourceNetwork.Default(
            network = createNetwork(),
            decimals = 6,
            contractAddress = "0xcontract",
            isFeatured = isFeatured,
            isPopular = isPopular,
        )

        private fun createNetwork() = Network(
            id = Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None),
            name = "Ethereum",
            currencySymbol = "ETH",
            derivationPath = Network.DerivationPath.None,
            isTestnet = false,
            standardType = Network.StandardType.ERC20,
            hasFiatFeeRate = true,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )
    }

    data class OfModel(
        val isFeatured: Boolean = false,
        val isPopular: Boolean = false,
        val isMainNetwork: Boolean = false,
        val isL2Network: Boolean = false,
        val expected: NetworkRank,
    )

    data class SourceNetworkModel(val network: SourceNetwork, val expected: NetworkRank)

    private data class RankedItem(val id: String, val rank: NetworkRank)
}