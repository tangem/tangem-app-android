package com.tangem.data.earn.vault

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.blockchains.ethereum.EthereumWalletManager
import com.tangem.blockchain.blockchains.ethereum.earnvault.EarnVaultProvisionerCallData
import com.tangem.blockchain.blockchains.ethereum.tokenmethods.TokenBalanceERC20TokenCallData
import com.tangem.blockchain.common.smartcontract.SmartContractCallData
import com.tangem.blockchain.extensions.Result
import com.tangem.blockchain.extensions.hexToBigInteger
import com.tangem.domain.earn.vault.EarnVaultContractReader
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

internal class DefaultEarnVaultContractReader @Inject constructor(
    private val walletManagersFacade: WalletManagersFacade,
    private val dispatchers: CoroutineDispatcherProvider,
) : EarnVaultContractReader {

    override suspend fun getProvisioner(
        userWalletId: UserWalletId,
        network: Network,
        vaultAddress: String,
    ): Either<EarnVaultError, String> = call(
        userWalletId = userWalletId,
        network = network,
        contractAddress = vaultAddress,
        callData = EarnVaultProvisionerCallData,
    ) { data ->
        EarnVaultProvisionerCallData.decodeAddress(data)?.right()
            ?: EarnVaultError.InvalidPreparation("Vault returned no provisioner address").left()
    }

    override suspend fun getTokenBalance(
        userWalletId: UserWalletId,
        network: Network,
        tokenAddress: String,
        owner: String,
        decimals: Int,
    ): Either<EarnVaultError, BigDecimal> = call(
        userWalletId = userWalletId,
        network = network,
        contractAddress = tokenAddress,
        callData = TokenBalanceERC20TokenCallData(owner),
    ) { data ->
        BigDecimal(data.hexToBigInteger(), decimals).stripTrailingZeros().right()
    }

    @Suppress("DEPRECATION")
    private suspend fun <T> call(
        userWalletId: UserWalletId,
        network: Network,
        contractAddress: String,
        callData: SmartContractCallData,
        decode: (String) -> Either<EarnVaultError.InvalidPreparation, T>,
    ): Either<EarnVaultError, T> = withContext(dispatchers.io) {
        val what = callData::class.simpleName
        val walletManager = runSuspendCatching { walletManagersFacade.getOrCreateWalletManager(userWalletId, network) }
            .getOrElse { error ->
                TangemLogger.e("Failed to get the wallet manager for $what", error)
                return@withContext EarnVaultError.Network(error).left()
            }

        val ethereumWalletManager = walletManager as? EthereumWalletManager
            ?: return@withContext EarnVaultError.InvalidPreparation("No EVM wallet manager").also {
                TangemLogger.e("Cannot read $what: ${it.reason}")
            }.left()

        when (val response = ethereumWalletManager.callContract(contractAddress, callData)) {
            is Result.Success -> decode(response.data).onLeft { TangemLogger.e("Cannot read $what: ${it.reason}") }
            is Result.Failure -> {
                TangemLogger.e("Failed to read $what", response.error)
                EarnVaultError.Network(response.error).left()
            }
        }
    }
}