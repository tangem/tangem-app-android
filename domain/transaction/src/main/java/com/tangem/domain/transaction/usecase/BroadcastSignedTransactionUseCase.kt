package com.tangem.domain.transaction.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.TransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError

class BroadcastSignedTransactionUseCase(
    private val transactionRepository: TransactionRepository,
) {

    suspend operator fun invoke(
        rawTransaction: String,
        userWalletId: UserWalletId,
        network: Network,
    ): Either<SendTransactionError, String> {
        val result = transactionRepository.broadcastSignedTransaction(
            rawTransaction = rawTransaction,
            userWalletId = userWalletId,
            network = network,
        )
        return when (result) {
            is Result.Failure -> SendTransactionUseCase.handleError(result).left()
            is Result.Success -> result.data.right()
        }
    }
}