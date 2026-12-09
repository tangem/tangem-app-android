package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.GaslessSendFailure
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.TransactionFeeExtended
import com.tangem.domain.transaction.usecase.gasless.CreateAndSendEvmGaslessTransactionUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** All steps go out as one gasless meta-transaction */
internal interface VaultGaslessSender {

    /** @return every step under the hash of the one transaction the service sent */
    suspend fun send(
        userWallet: UserWallet,
        batch: VerifiedVaultBatch,
        transactions: List<VaultStepTransaction>,
        fee: TransactionFeeExtended,
    ): Either<VaultSendError, List<VaultSentTransaction>>
}

internal class DefaultVaultGaslessSender @Inject constructor(
    private val createAndSendGasless: CreateAndSendEvmGaslessTransactionUseCase,
    private val repository: EarnVaultRepository,
    private val appScope: AppCoroutineScope,
) : VaultGaslessSender {

    override suspend fun send(
        userWallet: UserWallet,
        batch: VerifiedVaultBatch,
        transactions: List<VaultStepTransaction>,
        fee: TransactionFeeExtended,
    ): Either<VaultSendError, List<VaultSentTransaction>> {
        val userWalletId = userWallet.walletId
        var isRegistered = false
        var isSigned = false
        return createAndSendGasless.sendRegistered(
            userWallet = userWallet,
            transactionDataList = transactions.map(VaultStepTransaction::transaction),
            fee = fee,
        ) { payload ->
            isSigned = true
            val registration = EarnVaultRegistration.Gasless(
                marketId = batch.market.id,
                address = batch.owner,
                batchId = batch.batchId,
                payload = payload,
            )
            // An unregistered batch is never sent: the backend gets the payload only here
            isRegistered = repository.registerTransactions(userWalletId, registration)
                .onLeft { TangemLogger.e("Earn vault gasless batch ${batch.batchId} not registered; not sent: $it") }
                .isRight()
            isRegistered
        }
            .onRight { hash ->
                report(
                    userWalletId = userWalletId,
                    batch = batch,
                    result = EarnVaultSendResult.Sent(txHash = hash),
                    attempts = HASH_REPORT_ATTEMPTS,
                )
            }
            .onLeft { failure ->
                onFailure(userWalletId = userWalletId, batch = batch, failure = failure, isRegistered = isRegistered)
            }
            .mapLeft { failure -> toSendError(failure = failure, isSigned = isSigned) }
            .map { hash -> transactions.map { step -> VaultSentTransaction(type = step.type, txHash = hash) } }
    }

    private fun onFailure(
        userWalletId: UserWalletId,
        batch: VerifiedVaultBatch,
        failure: GaslessSendFailure,
        isRegistered: Boolean,
    ) {
        when (failure) {
            is GaslessSendFailure.NotSent -> if (isRegistered) {
                report(userWalletId, batch, EarnVaultSendResult.Failed(failure.cause.getDescription()))
            }
            is GaslessSendFailure.OutcomeUnknown -> TangemLogger.e(
                "Earn vault gasless batch ${batch.batchId} got no answer; it may still go on chain: " +
                    failure.cause.getDescription(),
            )
            GaslessSendFailure.Cancelled -> Unit
        }
    }

    /** The backend keeps a gasless batch under its id until it learns the hash */
    private fun report(
        userWalletId: UserWalletId,
        batch: VerifiedVaultBatch,
        result: EarnVaultSendResult,
        attempts: Int = 1,
    ) {
        appScope.launch {
            repeat(attempts) { attempt ->
                if (attempt > 0) delay(REPORT_RETRY_INTERVAL)
                repository.reportSendResult(
                    userWalletId = userWalletId,
                    networkId = batch.market.id.networkId,
                    id = batch.batchId,
                    result = result,
                )
                    .onRight { return@launch }
                    .onLeft { TangemLogger.e("Earn vault gasless batch ${batch.batchId} result not reported: $it") }
            }
        }
    }

    private fun toSendError(failure: GaslessSendFailure, isSigned: Boolean): VaultSendError = when (failure) {
        is GaslessSendFailure.NotSent -> VaultSendError.NotSent(error = failure.cause, isSigned = isSigned)
        is GaslessSendFailure.OutcomeUnknown -> VaultSendError.OutcomeUnknown(failure.cause)
        GaslessSendFailure.Cancelled -> VaultSendError.Signing(SendTransactionError.UserCancelledError)
    }

    private companion object {
        const val HASH_REPORT_ATTEMPTS = 3
        val REPORT_RETRY_INTERVAL = 2.seconds
    }
}