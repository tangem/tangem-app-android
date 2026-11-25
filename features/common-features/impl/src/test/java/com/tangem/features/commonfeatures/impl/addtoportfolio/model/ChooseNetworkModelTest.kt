package com.tangem.features.commonfeatures.impl.addtoportfolio.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.domain.managetokens.model.NetworkRank
import com.tangem.domain.markets.TokenMarketInfo
import com.tangem.features.commonfeatures.api.addtoportfolio.AvailableToAddAccount
import com.tangem.features.commonfeatures.api.addtoportfolio.SelectedPortfolio
import com.tangem.features.commonfeatures.impl.addtoportfolio.ChooseNetworkComponent
import com.tangem.features.managetokens.entity.NetworkLabelUM
import com.tangem.features.managetokens.entity.toNetworkLabelUM
import com.tangem.features.managetokens.featuretoggles.ManageTokensFeatureToggles
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

internal class ChooseNetworkModelTest {

    private val featureToggles: ManageTokensFeatureToggles = mockk()

    private val networks = linkedSetOf(
        network(networkId = "solana", contractAddress = "Es9vMF"),
        network(networkId = "arbitrum-one", contractAddress = null),
        network(networkId = "tron", contractAddress = "TR7NHq", isPopular = true),
        network(networkId = "ethereum", contractAddress = null),
        network(networkId = "binance-smart-chain", contractAddress = "0x55d3", isFeatured = true),
    )

    @Test
    fun `GIVEN ranking disabled WHEN model built THEN networks keep the backend order without DS rows`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns false

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.networks.map { it.id })
            .containsExactly("solana", "arbitrum-one", "tron", "ethereum", "binance-smart-chain")
            .inOrder()
        assertThat(state.rows).isEmpty()
    }

    @Test
    fun `GIVEN ranking enabled WHEN model built THEN rows are ranked and labelled by rank`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns true

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.rows.map { it.network.id to it.label })
            .containsExactly(
                "binance-smart-chain" to NetworkRank.FEATURED.toNetworkLabelUM(networkId = "binance-smart-chain"),
                "tron" to NetworkRank.POPULAR.toNetworkLabelUM(networkId = "tron"),
                "ethereum" to NetworkRank.MAIN.toNetworkLabelUM(networkId = "ethereum"),
                "arbitrum-one" to NetworkRank.MAIN_L2.toNetworkLabelUM(networkId = "arbitrum-one"),
                "solana" to null,
            )
            .inOrder()
    }

    @Test
    fun `GIVEN unranked token WHEN model built THEN its label is the token standard`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns true

        // Act
        val state = createModel(
            networks = linkedSetOf(network(networkId = "ethereum", contractAddress = "0xdac17f")),
        ).uiState.value

        // Assert
        assertThat(state.rows.single().label).isEqualTo(NetworkLabelUM.Text("ERC20"))
    }

    @Test
    fun `GIVEN unranked token on an L2 chain WHEN model built THEN it has no label`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns true

        // Act
        val state = createModel(
            networks = linkedSetOf(network(networkId = "arbitrum-one", contractAddress = "0xaf88d0")),
        ).uiState.value

        // Assert
        assertThat(state.rows.single().label).isNull()
    }

    @Test
    fun `GIVEN a network already picked WHEN model built THEN only its row is checked`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns true

        // Act
        val state = createModel(selectedNetworkId = "tron").uiState.value

        // Assert
        assertThat(state.rows.associate { it.network.id to it.isChecked }).isEqualTo(
            mapOf(
                "binance-smart-chain" to false,
                "tron" to true,
                "ethereum" to false,
                "arbitrum-one" to false,
                "solana" to false,
            ),
        )
    }

    @Test
    fun `GIVEN nothing picked WHEN model built THEN no row is checked`() {
        // Arrange
        every { featureToggles.isNetworksRankingRedesignEnabled } returns true

        // Act
        val state = createModel().uiState.value

        // Assert
        assertThat(state.rows.map { it.isChecked }).containsExactly(false, false, false, false, false)
    }

    private fun createModel(
        networks: Set<TokenMarketInfo.Network> = this.networks,
        selectedNetworkId: String? = null,
    ) = ChooseNetworkModel(
        paramsContainer = MutableParamsContainer(
            ChooseNetworkComponent.Params(
                selectedPortfolio = SelectedPortfolio(
                    userWallet = mockk(),
                    account = AvailableToAddAccount(
                        account = mockk(),
                        availableNetworks = networks,
                        addedNetworks = emptySet(),
                    ),
                    isAccountMode = false,
                    isAvailableMorePortfolio = false,
                ),
                callbacks = mockk(),
                selectedNetworkId = selectedNetworkId,
            ),
        ),
        checkCurrencyUnsupportedDelegate = mockk(),
        dispatchers = TestingCoroutineDispatcherProvider(),
        manageTokensFeatureToggles = featureToggles,
    )

    private fun network(
        networkId: String,
        contractAddress: String?,
        isFeatured: Boolean = false,
        isPopular: Boolean = false,
    ) = TokenMarketInfo.Network(
        networkId = networkId,
        isExchangeable = true,
        contractAddress = contractAddress,
        decimalCount = 6,
        isFeatured = isFeatured,
        isPopular = isPopular,
    )
}