package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import com.tangem.blockchain.blockchains.ethereum.gasless.EthereumGaslessDataProvider
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.walletmanager.WalletManagersFacade
import java.math.BigInteger

class GetGaslessExecutorNonceUseCase(
    private val walletManagersFacade: WalletManagersFacade,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        network: Network,
        address: String,
    ): Either<Throwable, BigInteger> = Either.catch {
        val walletManager = walletManagersFacade.getOrCreateWalletManager(userWalletId, network)
        val gaslessDataProvider = walletManager as? EthereumGaslessDataProvider
            ?: error("Network ${network.id} has no gasless executor")
        gaslessDataProvider.readGaslessExecutorNonce(address)
    }
}