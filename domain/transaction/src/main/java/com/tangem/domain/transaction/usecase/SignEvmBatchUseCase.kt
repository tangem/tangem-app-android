package com.tangem.domain.transaction.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.tangem.blockchain.common.TransactionData
import com.tangem.blockchain.extensions.Result
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.TransactionRepository
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.SignedEvmTransaction

/** Broadcast the result with [BroadcastSignedTransactionUseCase] in order: the nonces are consecutive. */
class SignEvmBatchUseCase(
    private val transactionRepository: TransactionRepository,
    private val signerProvider: TransactionSignerProvider,
) {

    suspend operator fun invoke(
        transactionData: List<TransactionData>,
        userWallet: UserWallet,
        network: Network,
    ): Either<SendTransactionError, List<SignedEvmTransaction>> {
        val result = transactionRepository.signEvmBatch(
            transactionData = transactionData,
            signer = signerProvider(userWallet),
            userWalletId = userWallet.walletId,
            network = network,
        )
        return when (result) {
            is Result.Failure -> SendTransactionUseCase.handleError(result).left()
            is Result.Success -> result.data.right()
        }
    }
}