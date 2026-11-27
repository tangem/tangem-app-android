package com.tangem.domain.transaction.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.common.TransactionSigner
import com.tangem.blockchain.extensions.Result
import com.tangem.common.test.domain.wallet.MockUserWalletFactory
import com.tangem.domain.models.network.Network
import com.tangem.domain.transaction.TransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.SignedEvmTransaction
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class SignEvmBatchUseCaseTest {

    private val transactionRepository: TransactionRepository = mockk()
    private val signerProvider: TransactionSignerProvider = mockk()

    private val useCase = SignEvmBatchUseCase(
        transactionRepository = transactionRepository,
        signerProvider = signerProvider,
    )

    private val userWallet = MockUserWalletFactory.create()
    private val network: Network = mockk()
    private val transactions: List<TransactionData> = listOf(mockk(), mockk())
    private val signer: TransactionSigner = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(transactionRepository, signerProvider)
        every { signerProvider(userWallet) } returns signer
    }

    @Test
    fun `GIVEN signing succeeds WHEN invoke THEN returns the batch signed by the wallet signer`() = runTest {
        // Arrange
        coEvery {
            transactionRepository.signEvmBatch(transactions, signer, userWallet.walletId, network)
        } returns Result.Success(signedBatch)

        // Act
        val actual = useCase(transactionData = transactions, userWallet = userWallet, network = network)

        // Assert
        assertThat(actual).isEqualTo(signedBatch.right())
    }

    @Test
    fun `GIVEN signing fails WHEN invoke THEN returns the blockchain error`() = runTest {
        // Arrange
        val error = BlockchainSdkError.UnsupportedOperation("Mantle signs one by one")
        coEvery {
            transactionRepository.signEvmBatch(transactions, signer, userWallet.walletId, network)
        } returns Result.Failure(error)

        // Act
        val actual = useCase(transactionData = transactions, userWallet = userWallet, network = network)

        // Assert
        assertThat(actual).isEqualTo(
            SendTransactionError.BlockchainSdkError(code = error.code, message = error.customMessage).left(),
        )
    }

    private companion object {
        val signedBatch = listOf(
            SignedEvmTransaction(rawTransaction = "0x01", txHash = "0xaa", nonce = 7.toBigInteger()),
            SignedEvmTransaction(rawTransaction = "0x02", txHash = "0xbb", nonce = 8.toBigInteger()),
        )
    }
}