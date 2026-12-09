package com.tangem.data.managetokens

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.ExcludedBlockchains
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.common.card.EllipticCurve
import com.tangem.data.common.network.NetworkFactory
import com.tangem.data.managetokens.BlockchainSupportWallets.FIRMWARE_4_51
import com.tangem.data.managetokens.BlockchainSupportWallets.FIRMWARE_4_52
import com.tangem.data.managetokens.BlockchainSupportWallets.createHotWallet
import com.tangem.data.managetokens.BlockchainSupportWallets.createWallet1
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.managetokens.model.CurrencyUnsupportedState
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
internal class DefaultManageTokensRepositoryTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()

    private val repository = DefaultManageTokensRepository(
        tangemTechApi = mockk(),
        userWalletsListRepository = userWalletsListRepository,
        manageTokensUpdateFetcher = mockk(),
        testnetTokensStorage = mockk(),
        excludedBlockchains = ExcludedBlockchains(),
        dispatchers = TestingCoroutineDispatcherProvider(),
        walletAccountsFetcher = mockk(),
        supportedAccountTypes = mockk(),
        networkFactory = NetworkFactory(ExcludedBlockchains()),
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(userWalletsListRepository)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CheckCurrencyUnsupportedState {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN wallet and network WHEN checkCurrencyUnsupportedState THEN reason is returned`(
            model: UnsupportedStateModel,
        ) = runTest {
            // Arrange
            every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(model.wallet))

            // Act
            val actual = repository.checkCurrencyUnsupportedState(
                userWalletId = model.wallet.walletId,
                rawNetworkId = model.blockchain.toNetworkId(),
                isMainNetwork = model.isMainNetwork,
            )

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            UnsupportedStateModel(
                description = "hot wallet, Hedera token",
                wallet = createHotWallet(),
                blockchain = Blockchain.Hedera,
                isMainNetwork = false,
                expected = CurrencyUnsupportedState.Token.NetworkTokensUnsupported(Blockchain.Hedera.fullName),
            ),
            UnsupportedStateModel(
                description = "hot wallet, Ethereum token",
                wallet = createHotWallet(),
                blockchain = Blockchain.Ethereum,
                isMainNetwork = false,
                expected = null,
            ),
            UnsupportedStateModel(
                description = "hot wallet, token on network without tokens",
                wallet = createHotWallet(),
                blockchain = Blockchain.Bitcoin,
                isMainNetwork = false,
                expected = null,
            ),
            UnsupportedStateModel(
                description = "hot wallet, Hedera coin",
                wallet = createHotWallet(),
                blockchain = Blockchain.Hedera,
                isMainNetwork = true,
                expected = CurrencyUnsupportedState.UnsupportedNetwork(Blockchain.Hedera.fullName),
            ),
            UnsupportedStateModel(
                description = "hot wallet, Ethereum coin",
                wallet = createHotWallet(),
                blockchain = Blockchain.Ethereum,
                isMainNetwork = true,
                expected = null,
            ),
            UnsupportedStateModel(
                description = "Wallet 1 below Solana tokens firmware, Solana token",
                wallet = createWallet1(firmware = FIRMWARE_4_51, curves = WALLET_1_CURVES),
                blockchain = Blockchain.Solana,
                isMainNetwork = false,
                expected = CurrencyUnsupportedState.Token.NetworkTokensUnsupported(Blockchain.Solana.fullName),
            ),
            UnsupportedStateModel(
                description = "Wallet 1 with Solana tokens firmware, Solana token",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = WALLET_1_CURVES),
                blockchain = Blockchain.Solana,
                isMainNetwork = false,
                expected = null,
            ),
            UnsupportedStateModel(
                description = "Wallet 1 without ed25519 wallet, Solana token",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = SECP256K1_ONLY),
                blockchain = Blockchain.Solana,
                isMainNetwork = false,
                expected = CurrencyUnsupportedState.Token.UnsupportedCurve(Blockchain.Solana.fullName),
            ),
            UnsupportedStateModel(
                description = "Wallet 1 without ed25519 wallet, Cardano token",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = SECP256K1_ONLY),
                blockchain = Blockchain.Cardano,
                isMainNetwork = false,
                expected = CurrencyUnsupportedState.Token.UnsupportedCurve(Blockchain.Cardano.fullName),
            ),
            UnsupportedStateModel(
                description = "Wallet 1, token on network without tokens",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = WALLET_1_CURVES),
                blockchain = Blockchain.Bitcoin,
                isMainNetwork = false,
                expected = CurrencyUnsupportedState.Token.UnsupportedCurve(Blockchain.Bitcoin.fullName),
            ),
            UnsupportedStateModel(
                description = "Wallet 1 without ed25519 wallet, Solana coin",
                wallet = createWallet1(firmware = FIRMWARE_4_52, curves = SECP256K1_ONLY),
                blockchain = Blockchain.Solana,
                isMainNetwork = true,
                expected = CurrencyUnsupportedState.UnsupportedNetwork(Blockchain.Solana.fullName),
            ),
            UnsupportedStateModel(
                description = "Wallet 1, Solana coin",
                wallet = createWallet1(firmware = FIRMWARE_4_51, curves = WALLET_1_CURVES),
                blockchain = Blockchain.Solana,
                isMainNetwork = true,
                expected = null,
            ),
        )
    }

    internal data class UnsupportedStateModel(
        val description: String,
        val wallet: UserWallet,
        val blockchain: Blockchain,
        val isMainNetwork: Boolean,
        val expected: CurrencyUnsupportedState?,
    ) {
        override fun toString(): String = description
    }

    private companion object {
        val WALLET_1_CURVES = setOf(EllipticCurve.Secp256k1, EllipticCurve.Ed25519)
        val SECP256K1_ONLY = setOf(EllipticCurve.Secp256k1)
    }
}