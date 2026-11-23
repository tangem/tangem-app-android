package com.tangem.features.earn.vault.impl.supplier

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory.createMarket
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class VaultMarketMatcherTest {

    private val currencies = MockCryptoCurrencyFactory()
    private val eth = currencies.createCoin(Blockchain.Ethereum)
    private val usdc = currencies.createToken(Blockchain.Ethereum, contractAddress = USDC, symbol = "USDC")
    private val weth = currencies.createToken(Blockchain.Ethereum, contractAddress = WETH, symbol = "WETH")
    private val matcher = VaultMarketMatcher()

    @ParameterizedTest
    @ProvideTestModels
    fun match(model: MatchModel) {
        // Act
        val actual = matcher.match(model.currencies, model.markets)

        // Assert
        assertThat(actual).containsExactlyElementsIn(model.expected)
    }

    data class MatchModel(
        val description: String,
        val currencies: List<CryptoCurrency>,
        val markets: List<EarnVaultMarket>,
        val expected: List<VaultMatch>,
    ) {
        override fun toString(): String = description
    }

    private fun provideTestModels(): List<MatchModel> {
        val ethMarket = createMarket(networkId = eth.network.rawId)
        val usdcMarket = createMarket(
            vaultId = "gtusdc",
            networkId = usdc.network.rawId,
            contractAddress = USDC.lowercase(),
        )
        val secondEthMarket = createMarket(vaultId = "second", networkId = eth.network.rawId)

        return listOf(
            MatchModel(
                description = "coin matches the native market",
                currencies = listOf(eth),
                markets = listOf(ethMarket),
                expected = listOf(VaultMatch(eth, ethMarket)),
            ),
            MatchModel(
                description = "token matches the market with its address in another case",
                currencies = listOf(eth, usdc),
                markets = listOf(usdcMarket),
                expected = listOf(VaultMatch(usdc, usdcMarket)),
            ),
            MatchModel(
                description = "market of another network matches nothing",
                currencies = listOf(eth),
                markets = listOf(createMarket(networkId = "arbitrum-one")),
                expected = emptyList(),
            ),
            MatchModel(
                description = "wrapped token does not match the wrapping coin market",
                currencies = listOf(weth),
                markets = listOf(createMarket(networkId = eth.network.rawId, isWrapNative = true)),
                expected = emptyList(),
            ),
            MatchModel(
                description = "coin matches every vault of its own",
                currencies = listOf(eth),
                markets = listOf(ethMarket, secondEthMarket),
                expected = listOf(VaultMatch(eth, ethMarket), VaultMatch(eth, secondEthMarket)),
            ),
        )
    }

    private companion object {
        const val USDC = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"
        const val WETH = "0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2"
    }
}