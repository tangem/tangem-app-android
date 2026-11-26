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
import java.math.BigInteger

internal class GetEvmPendingNonceUseCaseTest {

    private val transactionRepository: TransactionRepository = mockk()
    private val useCase = GetEvmPendingNonceUseCase(transactionRepository)

    private val network: Network = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(transactionRepository)
    }

    @Test
    fun `GIVEN the nonce is read WHEN invoke THEN returns it`() = runTest {
        // Arrange
        coEvery { transactionRepository.getEvmPendingNonce(USER_WALLET_ID, network) } returns Result.Success(NONCE)

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, network = network)

        // Assert
        assertThat(actual).isEqualTo(NONCE.right())
    }

    @Test
    fun `GIVEN the read fails WHEN invoke THEN returns the blockchain error`() = runTest {
        // Arrange
        val error = BlockchainSdkError.CustomError("timeout")
        coEvery { transactionRepository.getEvmPendingNonce(USER_WALLET_ID, network) } returns Result.Failure(error)

        // Act
        val actual = useCase(userWalletId = USER_WALLET_ID, network = network)

        // Assert
        assertThat(actual).isEqualTo(
            SendTransactionError.BlockchainSdkError(code = error.code, message = error.customMessage).left(),
        )
    }

    private companion object {
        val NONCE: BigInteger = BigInteger.valueOf(7)
        val USER_WALLET_ID = UserWalletId(stringValue = "011")
    }
}