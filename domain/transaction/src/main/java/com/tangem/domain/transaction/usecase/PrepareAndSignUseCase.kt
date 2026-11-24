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

class PrepareAndSignUseCase(
    private val transactionRepository: TransactionRepository,
    private val signerProvider: TransactionSignerProvider,
) {

    suspend operator fun invoke(
        transactionData: TransactionData,
        userWallet: UserWallet,
        network: Network,
    ): Either<SendTransactionError, ByteArray> {
        val signer = signerProvider(userWallet)
        val result = transactionRepository.prepareAndSign(
            transactionData = transactionData,
            userWalletId = userWallet.walletId,
            network = network,
            signer = signer,
        )
        return when (result) {
            is Result.Failure -> SendTransactionUseCase.handleError(result).left()
            is Result.Success -> result.data.right()
        }
    }

    suspend operator fun invoke(
        transactionData: List<TransactionData>,
        userWallet: UserWallet,
        network: Network,
    ): Either<SendTransactionError, List<ByteArray>> {
        val signer = signerProvider(userWallet)
        val result = transactionRepository.prepareAndSignMultiple(
            transactionData = transactionData,
            userWalletId = userWallet.walletId,
            network = network,
            signer = signer,
        )
        return when (result) {
            is Result.Failure -> SendTransactionUseCase.handleError(result).left()
            is Result.Success -> result.data.right()
        }
    }
}