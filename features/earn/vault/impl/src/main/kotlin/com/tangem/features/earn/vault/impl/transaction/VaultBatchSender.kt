package com.tangem.features.earn.vault.impl.transaction

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.right
import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultError
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSendResult
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.transaction.usecase.BroadcastSignedTransactionUseCase
import com.tangem.domain.transaction.usecase.GetEvmPendingNonceUseCase
import com.tangem.domain.transaction.usecase.SignEvmBatchUseCase
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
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

    /** The user signed the batch before it failed */
    val isSigned: Boolean get() = true

    data class Signing(val error: SendTransactionError) : VaultSendError {
        override val isSigned: Boolean get() = false
    }

    data object SignedCountMismatch : VaultSendError

    /** [sent] reached the network before [failedStep]; the backend marks the steps after it failed itself */
    data class StepFailed(
        val sent: List<VaultSentTransaction>,
        val failedStep: EarnVaultStepType,
        val error: SendTransactionError,
    ) : VaultSendError

    /** A gasless batch fails before the signature too, e.g. while its meta-transaction is built */
    data class NotSent(val error: SendTransactionError, override val isSigned: Boolean) : VaultSendError

    /**
     * The gasless service gave no answer, or a step's broadcast failed and the chain cannot tell whether it went;
     * [sent] reached the network before that step
     */
    data class OutcomeUnknown(
        val error: SendTransactionError,
        val sent: List<VaultSentTransaction> = emptyList(),
    ) : VaultSendError

    /** The backend did not recognise the signed batch at its registration, so none of it was sent */
    data object Refused : VaultSendError
}

internal class DefaultVaultBatchSender @Inject constructor(
    private val signEvmBatch: SignEvmBatchUseCase,
    private val broadcast: BroadcastSignedTransactionUseCase,
    private val getPendingNonce: GetEvmPendingNonceUseCase,
    private val getTransactionExecution: GetEvmTransactionExecutionUseCase,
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
        register(userWalletId, registration).bind()

        val sent = mutableListOf<VaultSentTransaction>()
        val networkId = registration.marketId.networkId
        for (step in registration.transactions) {
            broadcast(step.rawTransaction, userWalletId, network).onLeft { error ->
                when (stepOutcome(userWalletId, network, step)) {
                    StepOutcome.SENT -> Unit
                    StepOutcome.UNKNOWN -> raise(VaultSendError.OutcomeUnknown(error = error, sent = sent.toList()))
                    StepOutcome.NOT_SENT -> {
                        reportInBackground(
                            userWalletId = userWalletId,
                            networkId = networkId,
                            step = step,
                            result = EarnVaultSendResult.Failed(error.getDescription()),
                        )
                        raise(VaultSendError.StepFailed(sent = sent.toList(), failedStep = step.type, error = error))
                    }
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

    /**
     * A slow or failing backend must not hold the user's funds: the steps go out whatever the registration ends with,
     * unless the backend answers that it does not know the batch or its transactions
     */
    private suspend fun register(
        userWalletId: UserWalletId,
        registration: EarnVaultRegistration,
    ): Either<VaultSendError.Refused, Unit> {
        val result = withTimeoutOrNull(REGISTRATION_TIMEOUT) {
            repository.registerTransactions(userWalletId, registration)
        }
        val batchId = registration.batchId
        val error = result?.leftOrNull()
        return when {
            result == null -> {
                TangemLogger.e("Earn vault batch $batchId registration timed out; sending it")
                Unit.right()
            }
            error == EarnVaultError.UnknownTransaction || error == EarnVaultError.InvalidTransaction -> {
                TangemLogger.e("Earn vault batch $batchId refused by the backend; not sending it: $error")
                VaultSendError.Refused.left()
            }
            error != null -> {
                TangemLogger.e("Earn vault batch $batchId not registered; sending it: $error")
                Unit.right()
            }
            else -> Unit.right()
        }
    }

    /**
     * A broadcast can fail after the network took the transaction. A taken nonce tells only that some transaction took
     * it, so the step counts as sent once its own hash succeeded on chain; one still in the mempool has no receipt yet
     */
    private suspend fun stepOutcome(
        userWalletId: UserWalletId,
        network: Network,
        step: EarnVaultSignedStep,
    ): StepOutcome {
        val pendingNonce = getPendingNonce(userWalletId, network).getOrElse { error ->
            TangemLogger.e("Earn vault step ${step.txHash}: pending nonce not read: $error")
            return StepOutcome.UNKNOWN
        }
        if (pendingNonce <= step.nonce) return StepOutcome.NOT_SENT

        val execution = getTransactionExecution(userWalletId, network, step.txHash).getOrElse { error ->
            TangemLogger.e("Earn vault step ${step.txHash}: nonce ${step.nonce} is taken, receipt not read", error)
            return StepOutcome.UNKNOWN
        }
        TangemLogger.i("Earn vault step ${step.txHash}: nonce ${step.nonce} is taken, the step is $execution")
        return when (execution) {
            EvmTransactionExecution.Succeeded -> StepOutcome.SENT
            // The steps after a reverted one would revert too and only burn gas
            EvmTransactionExecution.Reverted -> StepOutcome.NOT_SENT
            EvmTransactionExecution.NotFound -> StepOutcome.UNKNOWN
        }
    }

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

    private enum class StepOutcome { SENT, NOT_SENT, UNKNOWN }

    private companion object {
        val REGISTRATION_TIMEOUT = 5.seconds
    }
}