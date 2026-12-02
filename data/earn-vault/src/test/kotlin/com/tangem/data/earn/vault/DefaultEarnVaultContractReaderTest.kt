package com.tangem.data.earn.vault

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.earnvault.EarnVaultProvisionerCallData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TokenBalanceERC20TokenCallData
import com.tangem.blockchain.common.BlockchainSdkError
import com.tangem.blockchain.common.WalletManager
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultEarnVaultContractReaderTest {

    private val walletManagersFacade: WalletManagersFacade = mockk()
    private val ethereumWalletManager: EthereumWalletManager = mockk()
    private val network: Network = mockk()
    private val userWalletId = UserWalletId("011")

    private val reader = DefaultEarnVaultContractReader(
        walletManagersFacade = walletManagersFacade,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    @Test
    fun `GIVEN vault returns an address WHEN getProvisioner THEN decoded address is returned`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns ethereumWalletManager
        coEvery { ethereumWalletManager.callContract(VAULT, EarnVaultProvisionerCallData) } returns
            Result.Success(RESPONSE)

        // Act
        val actual = reader.getProvisioner(userWalletId, network, VAULT)

        // Assert
        assertThat(actual).isEqualTo(PROVISIONER.right())
        coVerify(exactly = 1) { ethereumWalletManager.callContract(VAULT, EarnVaultProvisionerCallData) }
    }

    @Test
    fun `GIVEN contract call fails WHEN getProvisioner THEN network error is returned`() = runTest {
        // Arrange
        val error = BlockchainSdkError.CustomError("boom")
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns ethereumWalletManager
        coEvery { ethereumWalletManager.callContract(VAULT, EarnVaultProvisionerCallData) } returns
            Result.Failure(error)

        // Act
        val actual = reader.getProvisioner(userWalletId, network, VAULT)

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.Network(error).left())
    }

    @Test
    fun `GIVEN empty response WHEN getProvisioner THEN invalid preparation is returned`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns ethereumWalletManager
        coEvery { ethereumWalletManager.callContract(VAULT, EarnVaultProvisionerCallData) } returns
            Result.Success("0x")

        // Act
        val actual = reader.getProvisioner(userWalletId, network, VAULT)

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("Vault returned no provisioner address").left())
    }

    @Test
    fun `GIVEN not an EVM wallet manager WHEN getProvisioner THEN invalid preparation is returned`() = runTest {
        // Arrange
        val other: WalletManager = mockk()
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns other

        // Act
        val actual = reader.getProvisioner(userWalletId, network, VAULT)

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("No EVM wallet manager").left())
    }

    @Test
    fun `GIVEN no wallet manager WHEN getProvisioner THEN invalid preparation is returned`() = runTest {
        // Arrange
        coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns null

        // Act
        val actual = reader.getProvisioner(userWalletId, network, VAULT)

        // Assert
        assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("No EVM wallet manager").left())
    }

    @Nested
    inner class GetTokenBalance {

        private val callData = TokenBalanceERC20TokenCallData(OWNER)

        @Test
        fun `GIVEN token returns a balance WHEN getTokenBalance THEN decoded balance is returned`() = runTest {
            // Arrange
            coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns
                ethereumWalletManager
            coEvery { ethereumWalletManager.callContract(TOKEN, callData) } returns Result.Success(BALANCE_RESPONSE)

            // Act
            val actual = reader.getTokenBalance(userWalletId, network, TOKEN, OWNER, DECIMALS)

            // Assert
            assertThat(actual).isEqualTo(BigDecimal("0.005").right())
        }

        @Test
        fun `GIVEN contract call fails WHEN getTokenBalance THEN network error is returned`() = runTest {
            // Arrange
            val error = BlockchainSdkError.CustomError("boom")
            coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns
                ethereumWalletManager
            coEvery { ethereumWalletManager.callContract(TOKEN, callData) } returns Result.Failure(error)

            // Act
            val actual = reader.getTokenBalance(userWalletId, network, TOKEN, OWNER, DECIMALS)

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.Network(error).left())
        }

        @Test
        fun `GIVEN empty response WHEN getTokenBalance THEN zero balance is returned`() = runTest {
            // Arrange
            coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns
                ethereumWalletManager
            coEvery { ethereumWalletManager.callContract(TOKEN, callData) } returns Result.Success("0x")

            // Act
            val actual = reader.getTokenBalance(userWalletId, network, TOKEN, OWNER, DECIMALS)

            // Assert
            assertThat(actual).isEqualTo(BigDecimal.ZERO.right())
        }

        @Test
        fun `GIVEN not an EVM wallet manager WHEN getTokenBalance THEN invalid preparation is returned`() = runTest {
            // Arrange
            val other: WalletManager = mockk()
            coEvery { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) } returns other

            // Act
            val actual = reader.getTokenBalance(userWalletId, network, TOKEN, OWNER, DECIMALS)

            // Assert
            assertThat(actual).isEqualTo(EarnVaultError.InvalidPreparation("No EVM wallet manager").left())
        }
    }

    private companion object {
        const val DECIMALS = 18
        const val TOKEN = "0xc02aaa39b223fe8d0a0e5c4f27ead9083c756cc2"
        const val OWNER = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val BALANCE_RESPONSE = "0x0000000000000000000000000000000000000000000000000011c37937e08000"
        const val VAULT = "0xvault"
        const val PROVISIONER = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val RESPONSE = "0x000000000000000000000000dac17f958d2ee523a2206206994597c13d831ec7"
    }
}