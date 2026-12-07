package com.tangem.data.moneyaccount.currency

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.data.common.network.NetworkFactory
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.getSyncStrict
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultMoneyAccountCurrencyFactoryTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val networkFactory: NetworkFactory = mockk()
    private val userWallet: UserWallet = mockk()

    private val factory = DefaultMoneyAccountCurrencyFactory(
        excludedBlockchains = ExcludedBlockchains(),
        userWalletsListRepository = userWalletsListRepository,
        networkFactory = networkFactory,
    )

    @BeforeAll
    fun setUpAll() {
        mockkStatic(USER_WALLETS_LIST_REPOSITORY_EXT)
    }

    @AfterAll
    fun tearDownAll() {
        unmockkStatic(USER_WALLETS_LIST_REPOSITORY_EXT)
    }

    @BeforeEach
    fun setUp() {
        clearMocks(userWalletsListRepository, networkFactory)
        every { userWalletsListRepository.getSyncStrict(USER_WALLET_ID) } returns userWallet
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN money account currency WHEN create THEN token is built on its network and derivation`(
        model: CreateModel,
    ) {
        // Arrange
        val network = mockk<Network> {
            every { rawId } returns model.expectedBlockchain.id
            every { derivationPath } returns Network.DerivationPath.Custom(model.expectedDerivationPath)
        }
        every {
            networkFactory.create(
                blockchain = model.expectedBlockchain,
                derivationPath = Network.DerivationPath.Custom(model.expectedDerivationPath),
                userWallet = userWallet,
            )
        } returns network

        // Act
        val actual = factory.create(USER_WALLET_ID, model.currency)

        // Assert
        assertThat(actual.toTokenSnapshot()).isEqualTo(
            TokenSnapshot(
                network = network,
                rawId = model.expectedRawId,
                name = model.expectedSymbol,
                symbol = model.expectedSymbol,
                contractAddress = model.expectedContractAddress,
                decimals = 6,
            ),
        )
        verify(exactly = 1) {
            networkFactory.create(
                blockchain = model.expectedBlockchain,
                derivationPath = Network.DerivationPath.Custom(model.expectedDerivationPath),
                userWallet = userWallet,
            )
        }
    }

    private fun provideTestModels() = listOf(
        CreateModel(
            currency = MoneyAccountCurrency.USD,
            expectedBlockchain = Blockchain.Polygon,
            expectedDerivationPath = "m/44'/60'/999998'/0/0",
            expectedRawId = "usd-coin",
            expectedSymbol = "USDC",
            expectedContractAddress = "0x3c499c542cef5e3811e1192ce70d8cc03d5c3359",
        ),
        CreateModel(
            currency = MoneyAccountCurrency.EUR,
            expectedBlockchain = Blockchain.Base,
            expectedDerivationPath = "m/44'/60'/999997'/0/0",
            expectedRawId = "euro-coin",
            expectedSymbol = "EURC",
            expectedContractAddress = "0x60a3e35cc302bfa44cb288bc5a4f316fdb1adb42",
        ),
    )

    private fun CryptoCurrency.Token.toTokenSnapshot() = TokenSnapshot(
        network = network,
        rawId = id.rawCurrencyId?.value,
        name = name,
        symbol = symbol,
        contractAddress = contractAddress,
        decimals = decimals,
    )

    data class CreateModel(
        val currency: MoneyAccountCurrency,
        val expectedBlockchain: Blockchain,
        val expectedDerivationPath: String,
        val expectedRawId: String,
        val expectedSymbol: String,
        val expectedContractAddress: String,
    ) {
        override fun toString(): String = currency.name
    }

    private data class TokenSnapshot(
        val network: Network,
        val rawId: String?,
        val name: String,
        val symbol: String,
        val contractAddress: String,
        val decimals: Int,
    )

    private companion object {
        const val USER_WALLETS_LIST_REPOSITORY_EXT = "com.tangem.domain.common.wallets.UserWalletsListRepositoryExtKt"
        val USER_WALLET_ID = UserWalletId("011")
    }
}