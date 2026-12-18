package com.tangem.data.earn.repository.batch

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.core.remote.response.ApiResponse
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.CoinsResponse
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.offer.EarnVaultOffer
import com.tangem.domain.earn.offer.EarnVaultOffersSupplier
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnType
import com.tangem.pagination.BatchAction
import com.tangem.test.mock.earn.MockEarn
import io.mockk.MockKMatcherScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class EarnVaultRowsLoaderTest {

    private val tangemTechApi: TangemTechApi = mockk()
    private val supplier = FakeOffersSupplier()
    private val userWallet = MockUserWalletFactory.create()

    @BeforeEach
    fun setUp() {
        clearMocks(tangemTechApi)
        supplier.reset()
    }

    @Test
    fun `GIVEN read offers WHEN load THEN returns the vault row of the coin`() = runTest {
        // Arrange
        supplier.offers.value = listOf(offer())

        // Act
        val actual = loader(this).load(config(), userWallet)

        // Assert
        assertThat(actual.map { it.earnToken }).containsExactly(coinToken())
    }

    @Test
    fun `GIVEN a token offer WHEN load THEN its coin comes from the coin list whatever the address case`() = runTest {
        // Arrange
        val address = USDC_ADDRESS.uppercase()
        supplier.offers.value = listOf(offer(tokenAddress = address, tokenSymbol = "USDC", decimals = 6))
        coEvery { getCoins() } returns ApiResponse.Success(coinsResponse())

        // Act
        val actual = loader(this).load(config(), userWallet)

        // Assert
        assertThat(actual.map { it.earnToken }).containsExactly(
            EarnToken(
                apy = "0.021",
                networkId = "ethereum",
                rewardType = EarnRewardType.APY,
                type = EarnType.VAULT,
                tokenId = "usd-coin",
                tokenSymbol = "USDC",
                tokenName = "USDC",
                tokenAddress = address,
                decimalCount = 6,
                vault = MockEarn.earnTokenVault(),
            ),
        )
    }

    @Test
    fun `GIVEN the coin list fails WHEN load THEN only the token row is left out`() = runTest {
        // Arrange
        supplier.offers.value = listOf(offer(), offer(tokenAddress = USDC_ADDRESS, tokenSymbol = "USDC"))
        coEvery { getCoins() } returns
            ApiResponse.Error(ApiResponseError.NetworkException()) as ApiResponse<CoinsResponse>

        // Act
        val actual = loader(this).load(config(), userWallet)

        // Assert
        assertThat(actual.map { it.earnToken }).containsExactly(coinToken())
    }

    @Test
    fun `GIVEN the offers fail WHEN load THEN returns no rows instead of failing the page`() = runTest {
        // Arrange
        supplier.failure = IllegalStateException("markets")

        // Act
        val actual = loader(this).load(config(), userWallet)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN a network filter WHEN load THEN offers of other networks are left out`() = runTest {
        // Arrange
        supplier.offers.value = listOf(offer())

        // Act
        val actual = loader(this).load(config(networks = listOf("polygon-pos")), userWallet)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN the staking filter WHEN load THEN no vault rows and no reload when offers arrive`() = runTest {
        // Arrange
        val loader = loader(this)
        val reloads = collectReloads(loader)

        // Act
        val actual = loader.load(config(type = EarnType.STAKING), userWallet)
        supplier.offers.value = listOf(offer())
        advanceUntilIdle()

        // Assert
        assertThat(actual).isEmpty()
        assertThat(reloads).isEmpty()
        assertThat(supplier.refreshCount).isEqualTo(0)
    }

    @Test
    fun `GIVEN offers not read yet WHEN load THEN goes without them and reloads once they arrive`() = runTest {
        // Arrange
        val loader = loader(this)
        val reloads = collectReloads(loader)
        val config = config()

        // Act
        val actual = loader.load(config, userWallet)
        advanceUntilIdle()
        supplier.offers.value = listOf(offer())
        supplier.offers.value = listOf(offer(apy = BigDecimal("0.03")))
        advanceUntilIdle()

        // Assert
        assertThat(actual).isEmpty()
        assertThat(supplier.refreshCount).isEqualTo(1)
        assertThat(reloads).containsExactly(BatchAction.Reload(config))
    }

    @Test
    fun `GIVEN offers that arrive right after the first read WHEN load THEN returns them and does not reload`() =
        runTest {
            // Arrange
            supplier.reads.addAll(listOf(null, listOf(offer())))
            val loader = loader(this)

            // Act
            val actual = loader.load(config(), userWallet)
            val reloads = collectReloads(loader)
            supplier.offers.value = listOf(offer(apy = BigDecimal("0.03")))
            advanceUntilIdle()

            // Assert
            assertThat(actual.map { it.earnToken }).containsExactly(coinToken())
            assertThat(reloads).isEmpty()
            assertThat(supplier.refreshCount).isEqualTo(0)
        }

    @Test
    fun `GIVEN offers read before the list opened WHEN load THEN no reload`() = runTest {
        // Arrange
        supplier.offers.value = listOf(offer())
        val loader = loader(this)
        val reloads = collectReloads(loader)

        // Act
        loader.load(config(), userWallet)
        supplier.offers.value = listOf(offer(apy = BigDecimal("0.03")))
        advanceUntilIdle()

        // Assert
        assertThat(reloads).isEmpty()
    }

    @Test
    fun `GIVEN arrived offers only on other networks WHEN they arrive THEN no reload`() = runTest {
        // Arrange
        val loader = loader(this)
        val reloads = collectReloads(loader)

        // Act
        loader.load(config(networks = listOf("polygon-pos")), userWallet)
        supplier.offers.value = listOf(offer())
        advanceUntilIdle()

        // Assert
        assertThat(reloads).isEmpty()
    }

    private fun loader(scope: TestScope) = EarnVaultRowsLoader(
        offersSupplier = supplier,
        tangemTechApi = tangemTechApi,
        cryptoCurrencyFactory = CryptoCurrencyFactory(ExcludedBlockchains()),
        scope = scope,
    )

    private fun TestScope.collectReloads(
        loader: EarnVaultRowsLoader,
    ): List<BatchAction<Int, EarnTokensListConfig, Nothing>> {
        val reloads = mutableListOf<BatchAction<Int, EarnTokensListConfig, Nothing>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { loader.reloadActions().toList(reloads) }
        return reloads
    }

    private suspend fun MockKMatcherScope.getCoins() =
        tangemTechApi.getCoins(contractAddresses = any(), networkIds = any())

    private fun config(type: EarnType? = null, networks: List<String>? = null) = EarnTokensListConfig(
        type = type,
        networks = networks,
        isForEarn = false,
        isVaultsIncluded = true,
    )

    private fun offer(
        apy: BigDecimal? = BigDecimal("0.021"),
        tokenAddress: String? = null,
        tokenSymbol: String = "ETH",
        decimals: Int = 18,
    ) = EarnVaultOffer(
        vault = MockEarn.earnTokenVault(),
        networkId = "ethereum",
        apy = apy,
        tokenSymbol = tokenSymbol,
        tokenAddress = tokenAddress,
        decimals = decimals,
    )

    private fun coinToken() = EarnToken(
        apy = "0.021",
        networkId = "ethereum",
        rewardType = EarnRewardType.APY,
        type = EarnType.VAULT,
        tokenId = "ethereum",
        tokenSymbol = "ETH",
        tokenName = "Ethereum",
        tokenAddress = null,
        decimalCount = 18,
        vault = MockEarn.earnTokenVault(),
    )

    private fun coinsResponse() = CoinsResponse(
        imageHost = null,
        coins = listOf(
            CoinsResponse.Coin(
                id = "usd-coin",
                name = "USDC",
                symbol = "USDC",
                active = true,
                networks = listOf(
                    CoinsResponse.Coin.Network(networkId = "ethereum", contractAddress = USDC_ADDRESS),
                    CoinsResponse.Coin.Network(networkId = "polygon-pos", contractAddress = POLYGON_USDC_ADDRESS),
                ),
            ),
        ),
        total = 1,
    )

    /** [reads] scripts the answers of the next reads one by one; after them every read follows [offers] */
    private class FakeOffersSupplier : EarnVaultOffersSupplier {
        val offers = MutableStateFlow<List<EarnVaultOffer>?>(null)
        val reads = ArrayDeque<List<EarnVaultOffer>?>()
        var failure: Throwable? = null
        var refreshCount = 0

        fun reset() {
            offers.value = null
            reads.clear()
            failure = null
            refreshCount = 0
        }

        override fun offersFlow(): Flow<List<EarnVaultOffer>?> {
            failure?.let { error -> return flow { throw error } }
            return if (reads.isEmpty()) offers else flow { emit(reads.removeFirst()) }
        }

        override suspend fun refresh() {
            refreshCount++
        }
    }

    private companion object {
        const val USDC_ADDRESS = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val POLYGON_USDC_ADDRESS = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359"
    }
}