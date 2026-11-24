package com.tangem.domain.transaction.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.TransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class BroadcastSignedTransactionUseCaseTest {

    private val transactionRepository: TransactionRepository = mockk()
    private val useCase = BroadcastSignedTransactionUseCase(transactionRepository)

    private val network: Network = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(transactionRepository)
    }

    @Test
    fun `GIVEN broadcast succeeds WHEN invoke THEN returns the transaction hash`() = runTest {
        // Arrange
        coEvery {
            transactionRepository.broadcastSignedTransaction(RAW_TRANSACTION, userWalletId, network)
        } returns Result.Success(TX_HASH)

        // Act
        val actual = useCase(rawTransaction = RAW_TRANSACTION, userWalletId = userWalletId, network = network)

        // Assert
        assertThat(actual).isEqualTo(TX_HASH.right())
    }

    @Test
    fun `GIVEN broadcast fails WHEN invoke THEN returns the blockchain error`() = runTest {
        // Arrange
        val error = BlockchainSdkError.FailedToSendException
        coEvery {
            transactionRepository.broadcastSignedTransaction(RAW_TRANSACTION, userWalletId, network)
        } returns Result.Failure(error)

        // Act
        val actual = useCase(rawTransaction = RAW_TRANSACTION, userWalletId = userWalletId, network = network)

        // Assert
        assertThat(actual).isEqualTo(
            SendTransactionError.BlockchainSdkError(code = error.code, message = error.customMessage).left(),
        )
    }

    private companion object {
        const val RAW_TRANSACTION = "0x02f8"
        const val TX_HASH = "0xabc"

        val userWalletId = UserWalletId(stringValue = "011")
    }
}