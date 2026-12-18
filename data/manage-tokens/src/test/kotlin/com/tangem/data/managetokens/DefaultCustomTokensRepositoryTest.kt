package com.tangem.data.managetokens

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.common.card.EllipticCurve
import com.tangem.data.common.network.NetworkFactory
import com.tangem.data.managetokens.BlockchainSupportWallets.FIRMWARE_4_51
import com.tangem.data.managetokens.BlockchainSupportWallets.FIRMWARE_4_52
import com.tangem.data.managetokens.BlockchainSupportWallets.createHotWallet
import com.tangem.data.managetokens.BlockchainSupportWallets.createWallet1
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultCustomTokensRepositoryTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()

    private val repository = DefaultCustomTokensRepository(
        tangemTechApi = mockk(),
        userWalletsListRepository = userWalletsListRepository,
        excludedBlockchains = ExcludedBlockchains(),
        dispatchers = TestingCoroutineDispatcherProvider(),
        networkFactory = NetworkFactory(ExcludedBlockchains()),
        hederaTokenAddressResolver = mockk(),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(userWalletsListRepository)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetSupportedNetworks {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet WHEN getSupportedNetworks THEN supported networks with token support are returned`(
            model: SupportedNetworksModel,
        ) = runTest {
            // Arrange
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(model.wallet))

            // Act
            val actual = repository.getSupportedNetworks(
                userWalletId = model.wallet.walletId,
                allowedNetworkIds = ALLOWED.mapTo(mutableSetOf()) { Network.RawID(it.toNetworkId()) },
            )

            // Assert
            val canHandleTokensByBlockchain = actual.associate {
                Blockchain.fromNetworkId(it.rawId) to it.canHandleTokens
            }
            assertThat(canHandleTokensByBlockchain).containsExactlyEntriesIn(model.expected)
        }

        private fun provideTestModels() = listOf(
            SupportedNetworksModel(
                description = "hot wallet",
                wallet = createHotWallet(),
                expected = mapOf(
                    Blockchain.Ethereum to true,
                    Blockchain.Bitcoin to false,
                    Blockchain.Solana to true,
                    Blockchain.Cardano to true,
                    Blockchain.Quai to true,
                ),
            ),
            SupportedNetworksModel(
                description = "Wallet 1 below Solana tokens firmware",
                wallet = createWallet1(
                    firmware = FIRMWARE_4_51,
                    curves = setOf(EllipticCurve.Secp256k1, EllipticCurve.Ed25519),
                ),
                expected = mapOf(
                    Blockchain.Ethereum to true,
                    Blockchain.Bitcoin to false,
                    Blockchain.Solana to false,
                    Blockchain.Cardano to true,
                    Blockchain.Hedera to true,
                ),
            ),
            SupportedNetworksModel(
                description = "Wallet 1 without ed25519 wallet",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = setOf(EllipticCurve.Secp256k1)),
                expected = mapOf(
                    Blockchain.Ethereum to true,
                    Blockchain.Bitcoin to false,
                ),
            ),
        )
    }

    internal data class SupportedNetworksModel(
        val description: String,
        val wallet: UserWallet,
        val expected: Map<Blockchain, Boolean>,
    ) {
        override fun toString(): String = description
    }

    private companion object {
        val ALLOWED = listOf(
            Blockchain.Ethereum,
            Blockchain.EthereumTestnet,
            Blockchain.Bitcoin,
            Blockchain.Solana,
            Blockchain.Cardano,
            Blockchain.Chia,
            Blockchain.Hedera,
            Blockchain.Quai,
        )
    }
}