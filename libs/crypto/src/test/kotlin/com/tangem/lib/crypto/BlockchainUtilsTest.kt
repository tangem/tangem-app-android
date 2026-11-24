package com.tangem.lib.crypto

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.lib.crypto.BlockchainUtils.isPsbtSwapSupported
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import com.tangem.test.core.ProvideTestModels

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class BlockchainUtilsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun isPsbtSwapSupported(model: PsbtSwapModel) {
        // Act
        val actual = isPsbtSwapSupported(model.blockchain.toNetworkId())

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    internal data class PsbtSwapModel(val blockchain: Blockchain, val expected: Boolean)

    private fun provideTestModels() = listOf(
        // UTXO chains whose DEX swaps go through the SDK's PsbtProvider ([REDACTED_TASK_KEY] + [REDACTED_TASK_KEY])
        PsbtSwapModel(Blockchain.Bitcoin, expected = true),
        PsbtSwapModel(Blockchain.BitcoinTestnet, expected = true),
        PsbtSwapModel(Blockchain.Litecoin, expected = true),
        PsbtSwapModel(Blockchain.Dogecoin, expected = true),
        PsbtSwapModel(Blockchain.Dash, expected = true),
        PsbtSwapModel(Blockchain.BitcoinCash, expected = true),
        PsbtSwapModel(Blockchain.BitcoinCashTestnet, expected = true),
        // Other UTXO chains without PsbtProvider support must NOT be gated in
        PsbtSwapModel(Blockchain.Ravencoin, expected = false),
        PsbtSwapModel(Blockchain.Ducatus, expected = false),
        PsbtSwapModel(Blockchain.Clore, expected = false),
        PsbtSwapModel(Blockchain.Pepecoin, expected = false),
        // Non-UTXO chains
        PsbtSwapModel(Blockchain.Ethereum, expected = false),
        PsbtSwapModel(Blockchain.Solana, expected = false),
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetTokenStandardName {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN blockchain WHEN getTokenStandardName THEN returns its token standard`(model: StandardModel) {
            // Act
            val actual = BlockchainUtils.getTokenStandardName(model.blockchain)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            StandardModel(Blockchain.Ethereum, expected = "ERC20"),
            StandardModel(Blockchain.EthereumTestnet, expected = "ERC20"),
            StandardModel(Blockchain.BSC, expected = "BEP20"),
            StandardModel(Blockchain.BSCTestnet, expected = "BEP20"),
            StandardModel(Blockchain.Binance, expected = "BEP2"),
            StandardModel(Blockchain.BinanceTestnet, expected = "BEP2"),
            StandardModel(Blockchain.Tron, expected = "TRC20"),
            StandardModel(Blockchain.TronTestnet, expected = "TRC20"),
            StandardModel(Blockchain.Chiliz, expected = "CAP20"),
            StandardModel(Blockchain.ChilizTestnet, expected = "CAP20"),
            StandardModel(Blockchain.TON, expected = "TON"),
            StandardModel(Blockchain.Arbitrum, expected = null),
            StandardModel(Blockchain.Solana, expected = null),
        )
    }

    internal data class StandardModel(val blockchain: Blockchain, val expected: String?)
}