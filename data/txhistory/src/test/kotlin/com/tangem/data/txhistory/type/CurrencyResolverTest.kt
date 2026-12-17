package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.SdkToken
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class CurrencyResolverTest {

    private val coin = MockCryptoCurrencyFactory().createCoin(Blockchain.Polygon)
    private val requested = mutableListOf<String>()

    private val usdcCustom = customToken(coin.network, USDC, symbol = "USDC", decimals = 6, name = "USD Coin")

    @BeforeEach
    fun clearRequests() {
        requested.clear()
    }

    private fun resolver(
        cachedTokens: Set<CryptoCurrency.Token> = emptySet(),
        isCaseSensitive: Boolean = false,
    ) = currencyResolver(
        coin = coin,
        cachedTokens = cachedTokens,
        requestToken = { requested += it },
        isCaseSensitive = isCaseSensitive,
    )

    private fun cached(
        contractAddress: String = USDC,
        symbol: String = "CACHED",
        decimals: Int = 8,
    ) = cachedToken(
        network = coin.network,
        id = "usd-coin",
        contractAddress = contractAddress,
        symbol = symbol,
        decimals = decimals,
    )

    @Nested
    inner class TokenOf {

        @Test
        fun `GIVEN a cached token and a record of the same contract WHEN tokenOf THEN the cached token`() {
            // Arrange
            val cachedUsdc = cached()

            // Act
            val actual = resolver(setOf(cachedUsdc)).tokenOf(USDC_RECORD)

            // Assert
            assertThat(actual).isEqualTo(cachedUsdc)
            assertThat(requested).isEmpty()
        }

        @Test
        fun `GIVEN two tokens of one contract WHEN tokenOf THEN the first of them`() {
            // Arrange
            val own = cached(symbol = "OWN")

            // Act
            val actual = resolver(setOf(own, cached())).tokenOf(USDC_RECORD)

            // Assert
            assertThat(actual).isEqualTo(own)
        }

        @Test
        fun `GIVEN a token nobody cached WHEN tokenOf THEN a custom token of the record on the network of the coin`() {
            // Act
            val actual = resolver().tokenOf(USDC_RECORD)

            // Assert
            assertThat(actual).isEqualTo(usdcCustom)
        }

        @Test
        fun `GIVEN a token nobody cached WHEN tokenOf THEN the token has no backend id and no icon and keeps its contract`() {
            // Act
            val actual = resolver().tokenOf(USDC_RECORD)

            // Assert
            assertThat(actual.isCustom).isTrue()
            assertThat(actual.id.rawCurrencyId).isNull()
            assertThat(actual.iconUrl).isNull()
            assertThat(actual.contractAddress).isEqualTo(USDC)
        }

        @Test
        fun `GIVEN a token nobody cached WHEN tokenOf THEN nothing is requested`() {
            // Act
            resolver().tokenOf(USDC_RECORD)

            // Assert
            assertThat(requested).isEmpty()
        }

        @Test
        fun `GIVEN a record with negative decimals WHEN tokenOf THEN the decimals are zero`() {
            // Arrange
            val record = SdkToken(name = "Dai", symbol = "DAI", contractAddress = USDC, decimals = -1)

            // Act
            val actual = resolver().tokenOf(record)

            // Assert
            assertThat(actual).isEqualTo(customToken(coin.network, USDC, symbol = "DAI", decimals = 0, name = "Dai"))
        }

        @Test
        fun `GIVEN a case sensitive network WHEN tokenOf a record that differs from the cached contract by case THEN a custom token`() {
            // Arrange
            val cachedBsol = cached(contractAddress = MINT)
            val record = SdkToken(name = "bSOL", symbol = "bSOL", contractAddress = MINT.lowercase(), decimals = 9)

            // Act
            val actual = resolver(setOf(cachedBsol), isCaseSensitive = true).tokenOf(record)

            // Assert
            assertThat(actual).isEqualTo(
                customToken(coin.network, MINT.lowercase(), symbol = "bSOL", decimals = 9),
            )
        }

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        inner class Placeholders {

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN a record that lacks a name or a symbol WHEN tokenOf THEN they are replaced`(model: PlaceholderModel) {
                // Arrange
                val record = SdkToken(model.name, model.symbol, model.contract, decimals = 6)

                // Act
                val actual = resolver().tokenOf(record)

                // Assert
                assertThat(actual).isEqualTo(
                    customToken(
                        network = coin.network,
                        contractAddress = model.contract,
                        symbol = model.expectedSymbol,
                        decimals = 6,
                        name = model.expectedName,
                    ),
                )
            }

            private fun provideTestModels() = listOf(
                PlaceholderModel(
                    name = "USD Coin",
                    symbol = "",
                    contract = USDC,
                    expectedName = "USD Coin",
                    expectedSymbol = USDC,
                ),
                PlaceholderModel(
                    name = "",
                    symbol = "USDC",
                    contract = USDC,
                    expectedName = "USDC",
                    expectedSymbol = "USDC",
                ),
                PlaceholderModel(
                    name = "",
                    symbol = "",
                    contract = USDC,
                    expectedName = USDC,
                    expectedSymbol = USDC,
                ),
                PlaceholderModel(
                    name = "  ",
                    symbol = "  USDC ",
                    contract = USDC,
                    expectedName = "USDC",
                    expectedSymbol = "USDC",
                ),
                PlaceholderModel(
                    name = " USD Coin ",
                    symbol = " ",
                    contract = USDC,
                    expectedName = "USD Coin",
                    expectedSymbol = USDC,
                ),
                PlaceholderModel(
                    name = "",
                    symbol = "",
                    contract = MINT,
                    expectedName = MINT,
                    expectedSymbol = MINT,
                ),
                PlaceholderModel(
                    name = "",
                    symbol = "",
                    contract = "0x1234567890",
                    expectedName = "0x1234567890",
                    expectedSymbol = "0x1234567890",
                ),
                PlaceholderModel(
                    name = "",
                    symbol = "",
                    contract = "0x12345678901",
                    expectedName = "0x12345678901",
                    expectedSymbol = "0x12345678901",
                ),
            )
        }
    }

    @Nested
    inner class TokenAt {

        @Test
        fun `GIVEN a token the records name WHEN tokenAt THEN its custom token and nothing is requested`() {
            // Act
            val actual = resolver().tokenAt(USDC, known = listOf(USDC_RECORD))

            // Assert
            assertThat(actual).isEqualTo(usdcCustom)
            assertThat(requested).isEmpty()
        }

        @Test
        fun `GIVEN a token the records name and the cache has WHEN tokenAt THEN the cached token`() {
            // Arrange
            val cachedUsdc = cached()

            // Act
            val actual = resolver(setOf(cachedUsdc)).tokenAt(USDC, known = listOf(USDC_RECORD))

            // Assert
            assertThat(actual).isEqualTo(cachedUsdc)
            assertThat(requested).isEmpty()
        }

        @Test
        fun `GIVEN a token only the cache has WHEN tokenAt THEN the cached token and nothing is requested`() {
            // Arrange
            val cachedUsdc = cached()

            // Act
            val actual = resolver(setOf(cachedUsdc)).tokenAt(USDC, known = emptyList())

            // Assert
            assertThat(actual).isEqualTo(cachedUsdc)
            assertThat(requested).isEmpty()
        }

        @Test
        fun `GIVEN a token neither the records nor the cache know WHEN tokenAt THEN null and the token is requested once`() {
            // Act
            val actual = resolver(setOf(cached(contractAddress = OTHER)))
                .tokenAt(USDC, known = listOf(OTHER_RECORD))

            // Assert
            assertThat(actual).isNull()
            assertThat(requested).containsExactly(USDC)
        }

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        inner class SameContract {

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN contracts that differ by case or the 0x prefix WHEN an EVM network resolves THEN the same token`(
                model: ContractsModel,
            ) {
                // Arrange
                val cachedUsdc = cached(contractAddress = model.cachedContract)

                // Act
                val actual = resolver(setOf(cachedUsdc)).tokenAt(model.askedContract, known = emptyList())

                // Assert
                assertThat(actual).isEqualTo(cachedUsdc)
                assertThat(requested).isEmpty()
            }

            @ParameterizedTest
            @ProvideTestModels
            fun `GIVEN contracts that differ by case or the 0x prefix WHEN a case sensitive network resolves THEN another token`(
                model: ContractsModel,
            ) {
                // Arrange
                val cachedUsdc = cached(contractAddress = model.cachedContract)

                // Act
                val actual = resolver(setOf(cachedUsdc), isCaseSensitive = true)
                    .tokenAt(model.askedContract, known = emptyList())

                // Assert
                assertThat(actual).isNull()
                assertThat(requested).containsExactly(model.askedContract)
            }

            private fun provideTestModels() = listOf(
                ContractsModel(cachedContract = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", askedContract = USDC),
                ContractsModel(cachedContract = USDC, askedContract = "0xA0B86991C6218B36C1D19D4A2E9EB0CE3606EB48"),
                ContractsModel(cachedContract = USDC, askedContract = USDC.removePrefix("0x")),
                ContractsModel(cachedContract = USDC.removePrefix("0x"), askedContract = USDC),
                ContractsModel(cachedContract = "XDC$USDC_BODY", askedContract = USDC),
            )
        }

        @Test
        fun `GIVEN a case sensitive network WHEN tokenAt the exact contract THEN the cached token`() {
            // Arrange
            val cachedBsol = cached(contractAddress = MINT)

            // Act
            val actual = resolver(setOf(cachedBsol), isCaseSensitive = true).tokenAt(MINT, known = emptyList())

            // Assert
            assertThat(actual).isEqualTo(cachedBsol)
        }
    }

    @Nested
    inner class TokenByAddress {

        @Test
        fun `GIVEN a token nobody cached WHEN tokenByAddress THEN a custom token with the given decimals and a placeholder symbol`() {
            // Act
            val actual = resolver(isCaseSensitive = true).tokenByAddress(MINT, decimals = 9)

            // Assert
            assertThat(actual).isEqualTo(customToken(coin.network, MINT, symbol = MINT, decimals = 9))
        }

        @Test
        fun `GIVEN a token nobody cached WHEN tokenByAddress THEN the token is requested once`() {
            // Act
            resolver(isCaseSensitive = true).tokenByAddress(MINT, decimals = 9)

            // Assert
            assertThat(requested).containsExactly(MINT)
        }

        @Test
        fun `GIVEN a cached token WHEN tokenByAddress THEN the cached token and nothing is requested`() {
            // Arrange
            val cachedBsol = cached(contractAddress = MINT, symbol = "bSOL", decimals = 9)

            // Act
            val actual = resolver(setOf(cachedBsol), isCaseSensitive = true).tokenByAddress(MINT, decimals = 6)

            // Assert
            assertThat(actual).isEqualTo(cachedBsol)
            assertThat(requested).isEmpty()
        }
    }

    data class PlaceholderModel(
        val name: String,
        val symbol: String,
        val contract: String,
        val expectedName: String,
        val expectedSymbol: String,
    )

    data class ContractsModel(val cachedContract: String, val askedContract: String)

    private companion object {
        const val USDC_BODY = "a0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val USDC = "0x$USDC_BODY"
        const val OTHER = "0x6b175474e89094c44da98b954eedeac495271d0f"
        const val MINT = "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1"
        val USDC_RECORD = SdkToken(name = "USD Coin", symbol = "USDC", contractAddress = USDC, decimals = 6)
        val OTHER_RECORD = SdkToken(name = "Dai", symbol = "DAI", contractAddress = OTHER, decimals = 18)
    }
}