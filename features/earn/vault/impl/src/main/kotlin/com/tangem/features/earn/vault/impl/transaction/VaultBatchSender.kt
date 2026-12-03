package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.usecase.BroadcastSignedTransactionUseCase
import com.tangem.domain.transaction.usecase.GetEvmPendingNonceUseCase
import com.tangem.domain.transaction.usecase.SignEvmBatchUseCase
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

internal interface VaultBatchSender {

    suspend fun send(
        userWallet: UserWallet,
        network: Network,
        batch: VerifiedVaultBatch,
        transactions: List<VaultStepTransaction>,
    ): Either<VaultSendError, List<VaultSentTransaction>>
}

internal data class VaultSentTransaction(val type: EarnVaultStepType, val txHash: String)

internal sealed interface VaultSendError {

    data class Signing(val error: SendTransactionError) : VaultSendError

    data object SignedCountMismatch : VaultSendError

    /** [sent] reached the network before [failedStep]; the backend marks the steps after it failed itself */
    data class StepFailed(
        val sent: List<VaultSentTransaction>,
        val failedStep: EarnVaultStepType,
        val error: SendTransactionError,
    ) : VaultSendError

    data class NotSent(val error: SendTransactionError) : VaultSendError

    /** The gasless service gave no answer: the batch may still go on chain */
    data class OutcomeUnknown(val error: SendTransactionError) : VaultSendError
}

internal class DefaultVaultBatchSender @Inject constructor(
    private val signEvmBatch: SignEvmBatchUseCase,
    private val broadcast: BroadcastSignedTransactionUseCase,
    private val getPendingNonce: GetEvmPendingNonceUseCase,
    private val repository: EarnVaultRepository,
    private val appScope: AppCoroutineScope,
) : VaultBatchSender {

    override suspend fun send(
        userWallet: UserWallet,
        network: Network,
        batch: VerifiedVaultBatch,
        transactions: List<VaultStepTransaction>,
    ): Either<VaultSendError, List<VaultSentTransaction>> = either {
        val signed = signEvmBatch(transactions.map(VaultStepTransaction::transaction), userWallet, network)
            .mapLeft(VaultSendError::Signing)
            .bind()
        ensure(signed.size == transactions.size) { VaultSendError.SignedCountMismatch }

        val registration = EarnVaultRegistration.Signed(
            marketId = batch.market.id,
            address = batch.owner,
            batchId = batch.batchId,
            transactions = transactions.zip(signed) { step, transaction ->
                EarnVaultSignedStep(
                    type = step.type,
                    txHash = transaction.txHash,
                    rawTransaction = transaction.rawTransaction,
                    nonce = transaction.nonce,
                )
            },
        )
        // A closed screen must not cut the batch short: signed steps are not kept anywhere
        appScope.async { registerAndBroadcast(userWallet.walletId, network, registration) }.await().bind()
    }

    private suspend fun registerAndBroadcast(
        userWalletId: UserWalletId,
        network: Network,
        registration: EarnVaultRegistration.Signed,
    ): Either<VaultSendError, List<VaultSentTransaction>> = either {
        register(userWalletId, registration)

        val sent = mutableListOf<VaultSentTransaction>()
        val networkId = registration.marketId.networkId
        for (step in registration.transactions) {
            broadcast(step.rawTransaction, userWalletId, network).onLeft { error ->
                if (!isNonceTaken(userWalletId, network, step)) {
                    reportInBackground(
                        userWalletId = userWalletId,
                        networkId = networkId,
                        step = step,
                        result = EarnVaultSendResult.Failed(error.getDescription()),
                    )
                    raise(VaultSendError.StepFailed(sent = sent.toList(), failedStep = step.type, error = error))
                }
            }
            reportInBackground(
                userWalletId = userWalletId,
                networkId = networkId,
                step = step,
                result = EarnVaultSendResult.Sent(),
            )
            sent += VaultSentTransaction(type = step.type, txHash = step.txHash)
        }
        sent
    }

    /** A slow backend must not hold the user's funds: the steps go out whatever the registration ends with */
    private suspend fun register(userWalletId: UserWalletId, registration: EarnVaultRegistration) {
        val result = withTimeoutOrNull(REGISTRATION_TIMEOUT) {
            repository.registerTransactions(userWalletId, registration)
        }
        val batchId = registration.batchId
        when {
            result == null -> TangemLogger.e("Earn vault batch $batchId registration timed out; sending it")
            result.isLeft() -> TangemLogger.e("Earn vault batch $batchId not registered; sending it: $result")
        }
    }

    /** A broadcast can fail after the network took the transaction: a taken nonce tells it did */
    private suspend fun isNonceTaken(userWalletId: UserWalletId, network: Network, step: EarnVaultSignedStep): Boolean =
        getPendingNonce(userWalletId, network).fold(
            ifLeft = { error ->
                TangemLogger.e("Earn vault step ${step.txHash}: pending nonce not read: $error")
                false
            },
            ifRight = { pendingNonce ->
                val isTaken = pendingNonce > step.nonce
                if (isTaken) {
                    TangemLogger.i(
                        "Earn vault step ${step.txHash} counted as sent: nonce ${step.nonce} is taken",
                    )
                }
                isTaken
            },
        )

    private fun reportInBackground(
        userWalletId: UserWalletId,
        networkId: String,
        step: EarnVaultSignedStep,
        result: EarnVaultSendResult,
    ) {
        appScope.launch {
            repository.reportSendResult(
                userWalletId = userWalletId,
                networkId = networkId,
                id = step.txHash,
                result = result,
            ).onLeft { TangemLogger.e("Earn vault send result of ${step.txHash} not reported: $it") }
        }
    }

    private companion object {
        val REGISTRATION_TIMEOUT = 5.seconds
    }
}