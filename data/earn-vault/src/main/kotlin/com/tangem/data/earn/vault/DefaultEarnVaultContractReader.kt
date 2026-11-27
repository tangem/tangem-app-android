package com.tangem.data.earn.vault

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.earnvault.EarnVaultProvisionerCallData
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.earn.vault.EarnVaultContractReader
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class DefaultEarnVaultContractReader @Inject constructor(
    private val walletManagersFacade: WalletManagersFacade,
    private val dispatchers: CoroutineDispatcherProvider,
) : EarnVaultContractReader {

    override suspend fun getProvisioner(
        userWalletId: UserWalletId,
        network: Network,
        vaultAddress: String,
    ): Either<EarnVaultError, String> = withContext(dispatchers.io) {
        @Suppress("DEPRECATION")
        val walletManager = runSuspendCatching { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) }
            .getOrElse { error ->
                TangemLogger.e("Failed to get the wallet manager for the vault provisioner", error)
                return@withContext EarnVaultError.Network(error).left()
            }

        val ethereumWalletManager = walletManager as? EthereumWalletManager
            ?: return@withContext EarnVaultError.InvalidPreparation("No EVM wallet manager").also {
                TangemLogger.e("Cannot read the vault provisioner: ${it.reason}")
            }.left()

        when (val response = ethereumWalletManager.callContract(vaultAddress, EarnVaultProvisionerCallData)) {
            is Result.Success -> EarnVaultProvisionerCallData.decodeAddress(response.data)?.right()
                ?: EarnVaultError.InvalidPreparation("Vault returned no provisioner address").also {
                    TangemLogger.e("Cannot read the vault provisioner: ${it.reason}")
                }.left()
            is Result.Failure -> {
                TangemLogger.e("Failed to read the vault provisioner", response.error)
                EarnVaultError.Network(response.error).left()
            }
        }
    }
}