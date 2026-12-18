package com.tangem.data.txhistory.type

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.jointaccount.gas.JointRefundReceiverProvider
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.GaslessTransactionRepository
import com.tangem.domain.txhistory.repository.NetworkReserveProvider
import com.tangem.domain.txhistory.repository.TokenInfoRepository
import com.tangem.domain.yield.supply.YIELD_SUPPLY_ADDRESSES
import com.tangem.domain.yield.supply.YieldModuleAddressProvider
import com.tangem.test.core.ProvideTestModels
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class TxTypeReferenceTest {

    private val factory = MockCryptoCurrencyFactory()
    private val ethereum = factory.createCoin(Blockchain.Ethereum)
    private val tron = factory.createCoin(Blockchain.Tron)

    private val gaslessTransactionRepository: GaslessTransactionRepository = mockk()
    private val yieldModuleAddressProvider: YieldModuleAddressProvider = mockk()
    private val reserveProvider: NetworkReserveProvider = mockk()
    private val tokenInfoRepository: TokenInfoRepository = mockk(relaxUnitFun = true)

    init {
        coEvery { gaslessTransactionRepository.getGaslessFeeAddresses() } returns setOf(EVM_COLLECTOR, TRON_COLLECTOR)
        coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } returns YIELD_MODULE
        coEvery { reserveProvider.reserveOf(any(), any()) } returns RESERVE
        every { tokenInfoRepository.observeCachedTokensForNetwork(any(), any()) } returns
            MutableStateFlow<Set<CryptoCurrency.Token>>(emptySet())
    }

    @Nested
    inner class Loading {

        @Test
        fun `GIVEN an Ethereum account WHEN load THEN its yield module and the gasless collectors, lower case`() =
            runTest {
                // Act
                val actual = loader(ethereum).load()

                // Assert
                assertThat(actual.yieldModule).isEqualTo(YIELD_MODULE.lowercase())
                assertThat(actual.gaslessFeeCollectors).containsExactly(EVM_COLLECTOR.lowercase(), TRON_COLLECTOR.lowercase())
                assertThat(actual.refundReceivers).isEmpty()
                assertThat(actual.feeCollectors).isEqualTo(actual.gaslessFeeCollectors)
            }

        @Test
        fun `GIVEN a joint account WHEN load THEN the relayer its Safe refunds is a fee collector too`() = runTest {
            // Act
            val actual = loader(jointCoin()).load()

            // Assert
            assertThat(actual.refundReceivers).containsExactly(RELAYER.lowercase())
            assertThat(actual.feeCollectors).containsExactly(
                EVM_COLLECTOR.lowercase(),
                TRON_COLLECTOR.lowercase(),
                RELAYER.lowercase(),
            )
            assertThat(actual.gaslessFeeCollectors).doesNotContain(RELAYER.lowercase())
        }

        @Test
        fun `GIVEN a joint account and a backend that names no relayer WHEN load THEN the rest is still loaded`() =
            runTest {
                // Arrange
                val refundReceiver: JointRefundReceiverProvider = mockk()
                coEvery { refundReceiver.refundReceiver() } throws IllegalStateException("no address remembered")

                // Act
                val actual = loader(jointCoin(), refundReceiver).load()

                // Assert
                assertThat(actual.refundReceivers).isEmpty()
                assertThat(actual.gaslessFeeCollectors)
                    .containsExactly(EVM_COLLECTOR.lowercase(), TRON_COLLECTOR.lowercase())
                assertThat(actual.yieldModule).isEqualTo(YIELD_MODULE.lowercase())
            }

        @Test
        fun `GIVEN a Tron account WHEN load THEN only the gasless collectors, no yield module and no relayer`() =
            runTest {
                // Act
                val actual = loader(tron).load()

                // Assert
                assertThat(actual.yieldModule).isNull()
                assertThat(actual.refundReceivers).isEmpty()
                assertThat(actual.gaslessFeeCollectors).isNotEmpty()
                coVerify(exactly = 0) { yieldModuleAddressProvider.getOrFetch(any(), any()) }
            }

        @Test
        fun `GIVEN a yield module that cannot be read WHEN load THEN the rest is still loaded`() = runTest {
            // Arrange
            coEvery { yieldModuleAddressProvider.getOrFetch(any(), any()) } throws IllegalStateException("no node")

            // Act
            val actual = loader(ethereum).load()

            // Assert
            assertThat(actual.yieldModule).isNull()
            assertThat(actual.gaslessFeeCollectors).isNotEmpty()
        }
    }

    @Nested
    inner class XrpReserve {

        private val xrp = factory.createCoin(Blockchain.XRP)

        @Test
        fun `GIVEN an XRP account WHEN load THEN the reserve is in the reference and nothing else`() = runTest {
            // Arrange
            val loader = loader(xrp)

            // Act
            val actual = loader.load()

            // Assert
            assertThat(loader.isNeeded).isTrue()
            assertThat(actual.content()).isEqualTo(xrpContent(reserve = RESERVE))
            coVerify(exactly = 1) { reserveProvider.reserveOf(USER_WALLET_ID, xrp.network) }
            coVerify(exactly = 0) { gaslessTransactionRepository.getGaslessFeeAddresses() }
            coVerify(exactly = 0) { yieldModuleAddressProvider.getOrFetch(any(), any()) }
        }

        @Test
        fun `GIVEN a network that names no reserve WHEN load THEN the reserve is null`() = runTest {
            // Arrange
            coEvery { reserveProvider.reserveOf(any(), any()) } returns null

            // Act
            val actual = loader(xrp).load()

            // Assert
            assertThat(actual.content()).isEqualTo(xrpContent(reserve = null))
        }

        @Test
        fun `GIVEN a reserve that cannot be read WHEN load THEN it is null, the rest is empty, no retry`() = runTest {
            // Arrange
            coEvery { reserveProvider.reserveOf(any(), any()) } throws IllegalStateException("no node")

            // Act
            val actual = loader(xrp).load()

            // Assert
            assertThat(actual.content()).isEqualTo(xrpContent(reserve = null))
            coVerify(exactly = 1) { reserveProvider.reserveOf(any(), any()) }
        }

        @Test
        fun `GIVEN an XRP account WHEN the detector is created THEN the reserve is read at once`() = runTest {
            // Act
            detector(xrp)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { reserveProvider.reserveOf(USER_WALLET_ID, xrp.network) }
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EthereumYieldPayoutSources {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an Ethereum network WHEN load THEN the pools of the yield list are the payout sources`(
            blockchain: Blockchain,
        ) = runTest {
            // Arrange
            val coin = factory.createCoin(blockchain)

            // Act
            val actual = loader(coin).load()

            // Assert
            assertThat(actual.yieldPayoutSources).isEqualTo(YIELD_SUPPLY_ADDRESSES)
            assertThat(actual.yieldPayoutSources).contains(AAVE_POOL)
        }

        private fun provideTestModels() = listOf(Blockchain.Ethereum, Blockchain.Polygon)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NoYieldPayoutSources {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a network that is no Ethereum one WHEN load THEN there are no payout sources`(
            blockchain: Blockchain,
        ) = runTest {
            // Arrange
            val coin = factory.createCoin(blockchain)

            // Act
            val actual = loader(coin).load()

            // Assert
            assertThat(actual.yieldPayoutSources).isEmpty()
        }

        private fun provideTestModels() =
            listOf(Blockchain.Tron, Blockchain.XRP, Blockchain.Bitcoin, Blockchain.Solana)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NetworksThatDoNotReadReserve {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an Ethereum network or Tron WHEN load THEN reserve is null and the provider is not asked`(
            blockchain: Blockchain,
        ) = runTest {
            // Arrange
            val coin = factory.createCoin(blockchain)

            // Act
            val actual = loader(coin).load()

            // Assert
            assertThat(actual.reserve).isNull()
            coVerify(exactly = 0) { reserveProvider.reserveOf(any(), any()) }
        }

        private fun provideTestModels() = listOf(Blockchain.Ethereum, Blockchain.Tron)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class NetworksWithoutReference {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a network whose rules read nothing WHEN the detector is created THEN nothing is read`(
            blockchain: Blockchain,
        ) = runTest {
            // Arrange
            val coin = factory.createCoin(blockchain)

            // Act
            val isNeeded = loader(coin).isNeeded
            detector(coin)
            runCurrent()

            // Assert
            assertThat(isNeeded).isFalse()
            coVerify(exactly = 0) { gaslessTransactionRepository.getGaslessFeeAddresses() }
            coVerify(exactly = 0) { yieldModuleAddressProvider.getOrFetch(any(), any()) }
            coVerify(exactly = 0) { reserveProvider.reserveOf(any(), any()) }
        }

        private fun provideTestModels() = listOf(Blockchain.Bitcoin, Blockchain.Litecoin, Blockchain.Solana)
    }

    @Test
    fun `GIVEN an Ethereum account WHEN the detector is created THEN the data is read at once, before any transaction`() =
        runTest {
            // Act
            detector(ethereum)
            runCurrent()

            // Assert
            coVerify(exactly = 1) { gaslessTransactionRepository.getGaslessFeeAddresses() }
            coVerify(exactly = 1) { yieldModuleAddressProvider.getOrFetch(any(), any()) }
        }

    private fun TestScope.context(coin: CryptoCurrency.Coin) = TxTypeContext(
        address = ADDRESS,
        coin = coin,
        userWalletId = USER_WALLET_ID,
        scope = backgroundScope,
    )

    private fun TestScope.loader(
        coin: CryptoCurrency.Coin,
        refundReceiver: JointRefundReceiverProvider = refundReceiverProvider(RELAYER),
    ) = ReferenceLoader(
        context = context(coin),
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = refundReceiver,
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        networkReserveProvider = reserveProvider,
    )

    private fun TestScope.detector(coin: CryptoCurrency.Coin) = TxTypeDetector(
        context = context(coin),
        gaslessTransactionRepository = gaslessTransactionRepository,
        jointRefundReceiverProvider = refundReceiverProvider(RELAYER),
        yieldModuleAddressProvider = yieldModuleAddressProvider,
        tokenInfoRepository = tokenInfoRepository,
        excludedBlockchains = ExcludedBlockchains(),
        networkReserveProvider = reserveProvider,
    )

    private fun jointCoin(): CryptoCurrency.Coin {
        val network = ethereum.network
        val derivationPath = Network.DerivationPath.Joint(value = "m/44'/60'/888888'/0/2")
        val jointNetwork = network.copy(
            id = Network.ID(rawId = network.id.rawId, derivationPath = derivationPath),
            derivationPath = derivationPath,
        )

        return ethereum.copy(network = jointNetwork)
    }

    private fun Reference.content() = ReferenceContent(
        yieldModule = yieldModule,
        yieldPayoutSources = yieldPayoutSources,
        gaslessFeeCollectors = gaslessFeeCollectors,
        refundReceivers = refundReceivers,
        reserve = reserve,
    )

    private fun xrpContent(reserve: BigDecimal?) = ReferenceContent(
        yieldModule = null,
        yieldPayoutSources = emptySet(),
        gaslessFeeCollectors = emptySet(),
        refundReceivers = emptySet(),
        reserve = reserve,
    )

    private data class ReferenceContent(
        val yieldModule: String?,
        val yieldPayoutSources: Set<String>,
        val gaslessFeeCollectors: Set<String>,
        val refundReceivers: Set<String>,
        val reserve: BigDecimal?,
    )

    private companion object {
        const val ADDRESS = "0x35D71a34c30f618B333786Af4316c19161b261d2"
        const val EVM_COLLECTOR = "0xAf722F46145fbb106379d506ED3a5B96f110c8E5"
        const val TRON_COLLECTOR = "TSWsmaEDgWaE2VsP9tCBGh5GbBRbrdHSuZ"
        const val YIELD_MODULE = "0x00901A076785e0906d1028c7d6372d247bec7d61"
        const val AAVE_POOL = "0xa4d94019934d8333ef880abffbf2fdd611c762bd"
        const val RELAYER = "0x5F2C435dF8D00d0Cf842a52dd166B1dcD69734C2"
        val USER_WALLET_ID = UserWalletId("0123456789abcdef")
        val RESERVE: BigDecimal = BigDecimal.ONE
    }
}