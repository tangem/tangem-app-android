package com.tangem.data.earn.vault

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.earnvault.EarnVaultProvisionerCallData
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
import org.junit.jupiter.api.Test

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

    private companion object {
        const val VAULT = "0xvault"
        const val PROVISIONER = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val RESPONSE = "0x000000000000000000000000dac17f958d2ee523a2206206994597c13d831ec7"
    }
}