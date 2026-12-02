package com.tangem.domain.transaction.usecase.gasless

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigInteger

internal class GetGaslessExecutorNonceUseCaseTest {

    private val userWalletId = UserWalletId("011")
    private val network: Network = mockk {
        every { id } returns Network.ID(value = "ethereum", derivationPath = Network.DerivationPath.None)
    }
    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val walletManager: WalletManager = mockk(moreInterfaces = arrayOf(EthereumGaslessDataProvider::class))
    private val gaslessDataProvider = walletManager as EthereumGaslessDataProvider
    private val useCase = GetGaslessExecutorNonceUseCase(walletManagersFacade = walletManagersFacade)

    @BeforeEach
    fun resetMocks() {
        clearMocks(walletManagersFacade, walletManager)
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns walletManager
    }

    @Test
    fun `GIVEN executor answers WHEN invoke THEN its nonce for the address`() = runTest {
        // Arrange
        coEvery { gaslessDataProvider.getGaslessContractNonce(ADDRESS) } returns Result.Success(BigInteger.TEN)

        // Act
        val actual = useCase(userWalletId, network, ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(BigInteger.TEN.right())
    }

    @Test
    fun `GIVEN nonce read fails WHEN invoke THEN the failure and no fallback value`() = runTest {
        // Arrange
        val error = BlockchainSdkError.CustomError("rpc is down")
        coEvery { gaslessDataProvider.getGaslessContractNonce(ADDRESS) } returns Result.Failure(error)

        // Act
        val actual = useCase(userWalletId, network, ADDRESS)

        // Assert
        assertThat(actual).isEqualTo(error.left())
    }

    @Test
    fun `GIVEN network without a gasless executor WHEN invoke THEN failure`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns mockk<WalletManager>()

        // Act
        val actual = useCase(userWalletId, network, ADDRESS)

        // Assert
        assertThat(actual.leftOrNull()).isInstanceOf(IllegalStateException::class.java)
    }

    private companion object {
        const val ADDRESS = "0x0000000000000000000000000000000000000001"
    }
}