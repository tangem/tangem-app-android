package com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.transformers

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.components.bottomsheets.TangemBottomSheetConfig
import com.tangem.core.ui.extensions.stringReference
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency.SourceNetwork
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.network.Network
import com.tangem.domain.swap.models.SwapCryptoCurrency
import com.tangem.domain.swap.models.SwapCurrencies
import com.tangem.domain.swap.models.SwapCurrenciesGroup
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseTokenNetworkContentUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.entity.SwapChooseTokenNetworkUM
import com.tangem.features.swap.v2.impl.choosetoken.fromSupported.model.SwapChooseTokenFactory
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapChooseContentStateTransformerTest {

    private val tokenName = "Shiba Inu"

    @Test
    fun `GIVEN no available but availableForSwap present WHEN transform THEN content is SwapAvailable`() {
        // Arrange
        val pairs = swapCurrencies(available = emptyList(), availableForSwap = listOf(swapCryptoCurrency()))

        // Act
        val result = transformer(pairs).transform(prevState())

        // Assert
        assertThat(result.bottomSheetConfig.content)
            .isInstanceOf(SwapChooseTokenNetworkContentUM.SwapAvailable::class.java)
    }

    @Test
    fun `GIVEN no available and no availableForSwap WHEN transform THEN content is Error`() {
        // Arrange
        val pairs = swapCurrencies(available = emptyList(), availableForSwap = emptyList())

        // Act
        val result = transformer(pairs).transform(prevState())

        // Assert
        assertThat(result.bottomSheetConfig.content)
            .isInstanceOf(SwapChooseTokenNetworkContentUM.Error::class.java)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN available networks WHEN transform THEN networks are ordered by rank only when ranking is enabled`(
        model: OrderModel,
    ) {
        // Arrange
        val pairs = swapCurrencies(available = expressOrder, availableForSwap = emptyList())

        // Act
        val result = transformer(
            pairs = pairs,
            sourceNetworks = tokenNetworks,
            isNetworksRankingEnabled = model.isNetworksRankingEnabled,
        ).transform(prevState())

        // Assert
        val content = result.bottomSheetConfig.content as SwapChooseTokenNetworkContentUM.Content
        assertThat(content.swapNetworks.map { it.title })
            .containsExactlyElementsIn(model.expectedOrder.map(::stringReference))
            .inOrder()
    }

    private fun provideTestModels() = listOf(
        OrderModel(
            isNetworksRankingEnabled = true,
            expectedOrder = listOf(SOLANA, BSC, ETHEREUM, TRON, POLYGON, TON),
        ),
        OrderModel(
            isNetworksRankingEnabled = false,
            expectedOrder = listOf(ETHEREUM, POLYGON, TON, TRON, SOLANA, BSC),
        ),
    )

    data class OrderModel(val isNetworksRankingEnabled: Boolean, val expectedOrder: List<String>)

    /** /v1/coins order (by liquidity); TON is offered by express but not listed for the token */
    private val tokenNetworks = listOf(
        createSource(TRON),
        createSource(BSC, isPopular = true),
        createSource(POLYGON),
        SourceNetwork.Main(network = createNetwork(ETHEREUM), decimals = 18, isL2Network = false),
        createSource(SOLANA, isFeatured = true),
    )

    private val expressOrder = listOf(
        swapCryptoCurrency(ETHEREUM, isCoin = true),
        swapCryptoCurrency(POLYGON),
        swapCryptoCurrency(TON),
        swapCryptoCurrency(TRON),
        swapCryptoCurrency(SOLANA),
        swapCryptoCurrency(BSC),
    )

    private fun transformer(
        pairs: SwapCurrencies,
        sourceNetworks: List<SourceNetwork> = emptyList(),
        isNetworksRankingEnabled: Boolean = false,
    ) = SwapChooseContentStateTransformer(
        pairs = pairs,
        tokenName = tokenName,
        sourceNetworks = sourceNetworks,
        isNetworksRankingEnabled = isNetworksRankingEnabled,
        onNetworkClick = { _, _ -> },
        onDismiss = {},
        onSwapClick = {},
    )

    private fun swapCurrencies(
        available: List<SwapCryptoCurrency>,
        availableForSwap: List<SwapCryptoCurrency>,
    ): SwapCurrencies = SwapCurrencies.EMPTY.copy(
        fromGroup = SwapCurrenciesGroup(
            available = available,
            unavailable = emptyList(),
            isAfterSearch = false,
            availableForSwap = availableForSwap,
        ),
    )

    private fun swapCryptoCurrency(): SwapCryptoCurrency = SwapCryptoCurrency(
        currencyStatus = CryptoCurrencyStatus(currency = mockk<CryptoCurrency>(relaxed = true), value = mockk(relaxed = true)),
        providers = emptyList(),
    )

    private fun swapCryptoCurrency(rawId: String, isCoin: Boolean = false): SwapCryptoCurrency {
        val network = createNetwork(rawId)
        val currency = if (isCoin) {
            mockk<CryptoCurrency.Coin>(relaxed = true) { every { this@mockk.network } returns network }
        } else {
            mockk<CryptoCurrency.Token>(relaxed = true) { every { this@mockk.network } returns network }
        }
        return SwapCryptoCurrency(
            currencyStatus = CryptoCurrencyStatus(currency = currency, value = mockk(relaxed = true)),
            providers = emptyList(),
        )
    }

    private fun createSource(rawId: String, isFeatured: Boolean = false, isPopular: Boolean = false) =
        SourceNetwork.Default(
            network = createNetwork(rawId),
            decimals = 6,
            contractAddress = "0xdac17f958d2ee523a2206206994597c13d831ec7",
            isFeatured = isFeatured,
            isPopular = isPopular,
        )

    private fun createNetwork(rawId: String): Network {
        val derivationPath = Network.DerivationPath.None
        return Network(
            id = Network.ID(value = rawId, derivationPath = derivationPath),
            name = rawId,
            currencySymbol = "USDT",
            derivationPath = derivationPath,
            isTestnet = false,
            standardType = Network.StandardType.Unspecified(name = ""),
            hasFiatFeeRate = false,
            canHandleTokens = true,
            transactionExtrasType = Network.TransactionExtrasType.NONE,
            nameResolvingType = Network.NameResolvingType.NONE,
        )
    }

    private fun prevState(): SwapChooseTokenNetworkUM = SwapChooseTokenNetworkUM(
        bottomSheetConfig = TangemBottomSheetConfig(
            isShown = true,
            onDismissRequest = {},
            content = SwapChooseTokenNetworkContentUM.Loading(
                messageContent = SwapChooseTokenFactory.getErrorMessage(tokenName = tokenName, onDismiss = {}),
            ),
        ),
    )

    private companion object {
        const val ETHEREUM = "ethereum"
        const val POLYGON = "polygon-pos"
        const val TON = "the-open-network"
        const val TRON = "tron"
        const val SOLANA = "solana"
        const val BSC = "binance-smart-chain"
    }
}