package com.tangem.domain.transaction.usecase.gasless

import arrow.core.Either
import arrow.core.left
import com.tangem.blockchain.common.TransactionData
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.GaslessProtocolData
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.models.TransactionFeeExtended
import java.math.BigInteger

/**
 * Sends a transaction whose fee a relayer fronts. Mirrors the fee side, where [GetFeeForGaslessUseCase]
 * dispatches over the protocol resolvers: whichever produced the fee also sends it.
 */
class CreateAndSendGaslessTransactionUseCase(
    private val createAndSendEvmGaslessTransactionUseCase: CreateAndSendEvmGaslessTransactionUseCase,
    private val createAndSendTronGaslessTransactionUseCase: CreateAndSendTronGaslessTransactionUseCase,
    private val createAndSendSolanaGaslessTransactionUseCase: CreateAndSendSolanaGaslessTransactionUseCase,
) {

    /**
     * @param fee must be gasless — a native fee is a call-site bug and is rejected rather than sent, as
     * the EVM flow would otherwise fail deep inside signing.
     */
    suspend operator fun invoke(
        userWallet: UserWallet,
        transactionData: TransactionData,
        fee: TransactionFeeExtended,
    ): Either<SendTransactionError, String> {
        return when (fee.gaslessProtocolData) {
            null -> SendTransactionError.DataError("Gasless send called with a native fee").left()
            GaslessProtocolData.Evm -> createAndSendEvmGaslessTransactionUseCase(
                userWallet = userWallet,
                transactionData = transactionData.unwrapYieldSendUpgrade(),
                fee = fee,
            )
            is GaslessProtocolData.Tron -> createAndSendTronGaslessTransactionUseCase(
                userWallet = userWallet,
                transactionData = transactionData,
                fee = fee,
            )
            is GaslessProtocolData.Solana -> createAndSendSolanaGaslessTransactionUseCase(
                userWallet = userWallet,
                transactionData = transactionData,
                fee = fee,
            )
        }
    }

    suspend fun sendTracked(
        userWallet: UserWallet,
        transactionData: TransactionData,
        fee: TransactionFeeExtended,
        executorNonce: BigInteger?,
        onSigned: suspend (GaslessSignedMessage) -> Unit,
    ): Either<GaslessSendFailure, String> {
        if (fee.gaslessProtocolData != GaslessProtocolData.Evm) {
            val error = SendTransactionError.DataError("Tracked gasless send supports the EVM protocol only")
            return GaslessSendFailure.NotSent(error).left()
        }
        return createAndSendEvmGaslessTransactionUseCase.sendTracked(
            userWallet = userWallet,
            transactionData = transactionData.unwrapYieldSendUpgrade(),
            fee = fee,
            executorNonce = executorNonce,
            onSigned = onSigned,
        )
    }
}