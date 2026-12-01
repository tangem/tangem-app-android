package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import com.tangem.blockchain.common.TransactionReceiptProvider
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.walletmanager.WalletManagersFacade

class GetEvmTransactionExecutionUseCase(
    private val walletManagersFacade: WalletManagersFacade,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        network: Network,
        txHash: String,
    ): Either<Throwable, EvmTransactionExecution> = Either.catch {
        val walletManager = walletManagersFacade.getOrCreateWalletManager(userWalletId, network)
        val receiptProvider = walletManager as? TransactionReceiptProvider
            ?: error("Network ${network.id} provides no transaction receipts")
        when (val receiptResult = receiptProvider.getTransactionReceipt(txHash)) {
            is Result.Failure -> throw receiptResult.error
            is Result.Success -> when (receiptResult.data?.isSuccess) {
                null -> EvmTransactionExecution.NotFound
                true -> EvmTransactionExecution.Succeeded
                false -> EvmTransactionExecution.Reverted
            }
        }
    }
}