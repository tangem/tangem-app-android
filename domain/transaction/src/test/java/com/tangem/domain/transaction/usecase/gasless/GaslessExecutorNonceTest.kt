package com.tangem.domain.transaction.usecase.gasless

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.blockchains.ethereum.models.EIP7702AuthorizationData
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.extensions.Result
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class GaslessExecutorNonceTest {

    private val walletManager: EthereumWalletManager = mockk()
    private val readError = BlockchainSdkError.CustomError("execution reverted")

    @BeforeEach
    fun resetMocks() {
        clearMocks(walletManager)
        coEvery { walletManager.getGaslessContractNonce(ADDRESS) } returns Result.Failure(readError)
        coEvery { walletManager.prepareEIP7702AuthorizationData(isV2 = true) } returns Result.Success(
            EIP7702AuthorizationData(
                chainId = 137,
                nonce = BigInteger.ONE,
                data = byteArrayOf(),
                executorAddress = EXECUTOR_ADDRESS,
            ),
        )
    }

    @Test
    fun `GIVEN executor answers WHEN read THEN its nonce and the code is not read`() = runTest {
        // Arrange
        coEvery { walletManager.getGaslessContractNonce(ADDRESS) } returns Result.Success(BigInteger.valueOf(5))

        // Act
        val actual = walletManager.readGaslessExecutorNonce(ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(BigInteger.valueOf(5))
        coVerify(exactly = 0) { walletManager.getCode(any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN nonce read fails WHEN read THEN zero only for an account outside the executor`(model: CodeModel) =
        runTest {
            // Arrange
            coEvery { walletManager.getCode(ADDRESS) } returns model.code

            // Act
            val actual = runCatching { walletManager.readGaslessExecutorNonce(ADDRESS) }

            // Assert
            assertThat(actual.getOrNull()).isEqualTo(model.expectedNonce)
            assertThat(actual.exceptionOrNull()).isSameInstanceAs(readError.takeIf { model.expectedNonce == null })
        }

    @Test
    fun `GIVEN foreign delegate and no executor address WHEN read THEN the read error`() = runTest {
        // Arrange
        coEvery { walletManager.getCode(ADDRESS) } returns Result.Success("0xef0100$FOREIGN_DELEGATE")
        coEvery { walletManager.prepareEIP7702AuthorizationData(isV2 = true) } returns
            Result.Failure(BlockchainSdkError.CustomError("rpc is down"))

        // Act
        val actual = runCatching { walletManager.readGaslessExecutorNonce(ADDRESS) }.exceptionOrNull()

        // Assert
        assertThat(actual).isSameInstanceAs(readError)
    }

    @Test
    fun `GIVEN provider that cannot read code WHEN nonce read fails THEN the read error`() = runTest {
        // Arrange
        val provider: EthereumGaslessDataProvider = mockk()
        coEvery { provider.getGaslessContractNonce(ADDRESS) } returns Result.Failure(readError)

        // Act
        val actual = runCatching { provider.readGaslessExecutorNonce(ADDRESS) }.exceptionOrNull()

        // Assert
        assertThat(actual).isSameInstanceAs(readError)
    }

    private fun provideTestModels() = listOf(
        CodeModel(name = "no code", code = Result.Success("0x"), expectedNonce = BigInteger.ZERO),
        CodeModel(
            name = "delegated to another contract",
            code = Result.Success("0xef0100$FOREIGN_DELEGATE"),
            expectedNonce = BigInteger.ZERO,
        ),
        CodeModel(
            name = "delegated to the executor",
            code = Result.Success("0xef0100${EXECUTOR_ADDRESS.removePrefix("0x").lowercase()}"),
            expectedNonce = null,
        ),
        CodeModel(
            name = "delegated to the executor, upper case",
            code = Result.Success("0xEF0100${EXECUTOR_ADDRESS.removePrefix("0x").uppercase()}"),
            expectedNonce = null,
        ),
        CodeModel(name = "contract account", code = Result.Success("0x608060405234"), expectedNonce = null),
        CodeModel(
            name = "code unavailable",
            code = Result.Failure(BlockchainSdkError.CustomError("rpc is down")),
            expectedNonce = null,
        ),
    )

    internal data class CodeModel(
        val name: String,
        val code: Result<String>,
        val expectedNonce: BigInteger?,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        const val ADDRESS = "0x0000000000000000000000000000000000000001"
        const val EXECUTOR_ADDRESS = "0x02a35743C4170A3685271708399311801a230cf0"
        const val FOREIGN_DELEGATE = "63c0c19a282a1b52b07dd5a65b58948a07dae32b"
    }
}