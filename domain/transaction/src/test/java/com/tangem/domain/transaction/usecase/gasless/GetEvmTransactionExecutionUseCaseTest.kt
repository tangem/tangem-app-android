package com.tangem.domain.transaction.usecase.gasless

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.network.EthereumTransactionReceipt
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionReceiptProvider
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GetEvmTransactionExecutionUseCaseTest {

    private val userWalletId = UserWalletId("011")
    private val network: Network = mockk {
        every { id } returns Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None)
    }
    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val walletManager: WalletManager = mockk(moreInterfaces = arrayOf(TransactionReceiptProvider::class))
    private val receiptProvider = walletManager as TransactionReceiptProvider
    private val useCase = GetEvmTransactionExecutionUseCase(walletManagersFacade = walletManagersFacade)

    @BeforeEach
    fun resetMocks() {
        clearMocks(walletManagersFacade, walletManager)
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns walletManager
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN receipt lookup answers WHEN invoke THEN execution follows the receipt`(model: ReceiptModel) = runTest {
        // Arrange
        coEvery { receiptProvider.getTransactionReceipt(TX_HASH) } returns Result.Success(model.receipt)

        // Act
        val actual = useCase(userWalletId, network, TX_HASH)

        // Assert
        assertThat(actual).isEqualTo(model.expected.right())
    }

    @Test
    fun `GIVEN receipt lookup fails WHEN invoke THEN the failure and no execution`() = runTest {
        // Arrange
        val error = BlockchainSdkError.CustomError("rpc is down")
        coEvery { receiptProvider.getTransactionReceipt(TX_HASH) } returns Result.Failure(error)

        // Act
        val actual = useCase(userWalletId, network, TX_HASH)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }

    @Test
    fun `GIVEN network without receipts WHEN invoke THEN failure`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns mockk<WalletManager>()

        // Act
        val actual = useCase(userWalletId, network, TX_HASH)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    private fun provideTestModels() = listOf(
        ReceiptModel(receipt = receipt(isSuccess = true), expected = EvmTransactionExecution.Succeeded),
        ReceiptModel(receipt = receipt(isSuccess = false), expected = EvmTransactionExecution.Reverted),
        ReceiptModel(receipt = null, expected = EvmTransactionExecution.NotFound),
    )

    private fun receipt(isSuccess: Boolean): EthereumTransactionReceipt = mockk {
        every { this@mockk.isSuccess } returns isSuccess
    }

    data class ReceiptModel(val receipt: EthereumTransactionReceipt?, val expected: EvmTransactionExecution)

    private companion object {
        const val TX_HASH = "0xhash"
    }
}