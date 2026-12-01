package com.tangem.features.tangempay.withdraw.bank.preview.completion

import arrow.core.getOrElse
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpRecipient
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.domain.tangempay.repository.BankWithdrawAttemptStore
import com.tangem.domain.transaction.models.EvmTransactionExecution
import com.tangem.domain.transaction.models.GaslessSignedMessage
import com.tangem.domain.transaction.usecase.gasless.GetEvmTransactionExecutionUseCase
import com.tangem.domain.transaction.usecase.gasless.GetGaslessExecutorNonceUseCase
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import com.tangem.utils.time.CurrentTimeProvider
import java.math.BigDecimal
import java.math.BigInteger
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

internal class BankWithdrawAttempts @Inject constructor(
    private val store: BankWithdrawAttemptStore,
    private val getGaslessExecutorNonceUseCase: GetGaslessExecutorNonceUseCase,
    private val getEvmTransactionExecutionUseCase: GetEvmTransactionExecutionUseCase,
    private val currentTimeProvider: CurrentTimeProvider,
) {

    suspend fun findUnsettledIdempotencyKey(
        userWalletId: UserWalletId,
        productInstanceId: String,
        rail: BankRail,
        recipient: BankOfframpRecipient,
    ): String? {
        val saved = recipient as? BankOfframpRecipient.Saved ?: return null
        return runSuspendCatching { store.getAll(userWalletId) }
            .getOrNull()
            ?.firstOrNull { attempt ->
                attempt.productInstanceId == productInstanceId &&
                    attempt.rail == rail &&
                    attempt.isRecipientSaved &&
                    attempt.bankAccountId == saved.bankAccountId &&
                    !attempt.isAcceptedByRelayer
            }
            ?.idempotencyKey
    }

    suspend fun resolvePending(
        userWalletId: UserWalletId,
        network: Network,
        request: BankWithdrawSendRequest,
    ): PendingWithdrawAttempt {
        val ofProduct = runSuspendCatching { store.getAll(userWalletId) }
            .getOrElse { cause ->
                logger.e("Stored bank withdraw attempts cannot be read", cause)
                return PendingWithdrawAttempt.Unavailable
            }
            .filter { it.productInstanceId == request.productInstanceId }
        val (matching, others) = ofProduct.partition { it.isFor(request) }
        val acceptedElsewhere = others.filter { it.isAcceptedByRelayer }
        val accountAddress = (matching + acceptedElsewhere).firstOrNull()?.accountAddress
            ?: return PendingWithdrawAttempt.None
        val nonce = getGaslessExecutorNonceUseCase(userWalletId, network, accountAddress).getOrElse { cause ->
            logger.e("Executor nonce is unavailable, ${ofProduct.size} bank withdraw attempt(s) stay unresolved", cause)
            return if (matching.isEmpty()) PendingWithdrawAttempt.None else PendingWithdrawAttempt.Unavailable
        }
        val (settled, pending) = matching.partition { it.executorNonce < nonce }
        val (seen, unseen) = settled.partition { it.isOutcomeReported || isSuperseded(userWalletId, network, it) }
        remove(userWalletId, seen)
        val inFlight = (pending + acceptedElsewhere.filter { it.executorNonce >= nonce })
            .filter { isInFlight(userWalletId = userWalletId, network = network, attempt = it, nonce = nonce) }
        return when {
            unseen.isNotEmpty() -> {
                logger.i("Bank withdraw attempts ${unseen.map { it.id }} settled before their outcome was shown")
                PendingWithdrawAttempt.Unseen(unseen)
            }
            inFlight.isNotEmpty() -> {
                logger.i(
                    "Bank withdraw attempts ${inFlight.map { it.id }} are accepted and not executed at nonce $nonce",
                )
                PendingWithdrawAttempt.Unresolved
            }
            pending.isEmpty() -> PendingWithdrawAttempt.None
            pending.all { it.executorNonce == nonce } -> PendingWithdrawAttempt.Unexecuted(pending.first())
            else -> {
                logger.e(
                    "Bank withdraw attempts ${pending.map { it.id }} signed with executor nonces " +
                        "${pending.map { it.executorNonce }} are unresolved at nonce $nonce",
                )
                PendingWithdrawAttempt.Unresolved
            }
        }
    }

    private suspend fun isInFlight(
        userWalletId: UserWalletId,
        network: Network,
        attempt: BankWithdrawAttempt,
        nonce: BigInteger,
    ): Boolean {
        val txHash = attempt.txHash ?: return false
        val execution = getEvmTransactionExecutionUseCase(userWalletId, network, txHash)
            .onLeft { cause ->
                logger.e(
                    "Receipt of $txHash accepted for attempt ${attempt.id} is unavailable",
                    cause,
                    shouldSanitize = false,
                )
            }
            .getOrNull()
        return when (execution) {
            EvmTransactionExecution.Reverted -> false
            EvmTransactionExecution.NotFound -> !isAbandoned(attempt = attempt, txHash = txHash, nonce = nonce)
            EvmTransactionExecution.Succeeded,
            null,
            -> true
        }
    }

    private fun isAbandoned(attempt: BankWithdrawAttempt, txHash: String, nonce: BigInteger): Boolean {
        val waited = (currentTimeProvider.nowMillis() - attempt.signedAtMillis).milliseconds
        val isAbandoned = attempt.executorNonce == nonce && waited >= ACCEPTED_SEND_MINING_WAIT
        if (isAbandoned) {
            logger.e(
                "$txHash accepted for attempt ${attempt.id} has no receipt $waited after signing, " +
                    "the attempt no longer blocks a send with its executor nonce",
                shouldSanitize = false,
            )
        }
        return isAbandoned
    }

    suspend fun isSuperseded(userWalletId: UserWalletId, network: Network, attempt: BankWithdrawAttempt): Boolean =
        attempt.competingTxHashes.any { competingTxHash ->
            getEvmTransactionExecutionUseCase(userWalletId, network, competingTxHash)
                .onLeft { cause ->
                    logger.e(
                        "Receipt of $competingTxHash competing with attempt ${attempt.id} is unavailable",
                        cause,
                        shouldSanitize = false,
                    )
                }
                .getOrNull() == EvmTransactionExecution.Succeeded
        }

    suspend fun readNonceState(
        userWalletId: UserWalletId,
        network: Network,
        attempt: BankWithdrawAttempt,
    ): ExecutorNonceState {
        val nonce = getGaslessExecutorNonceUseCase(userWalletId, network, attempt.accountAddress).getOrElse { cause ->
            logger.e("Executor nonce is unavailable after bank withdraw attempt ${attempt.id} was refused", cause)
            return ExecutorNonceState.Unavailable
        }
        logger.e(
            "Bank withdraw attempt ${attempt.id} signed with executor nonce ${attempt.executorNonce} " +
                "was refused at nonce $nonce",
        )
        return when {
            nonce == attempt.executorNonce -> ExecutorNonceState.Unchanged
            nonce > attempt.executorNonce -> ExecutorNonceState.Moved
            else -> ExecutorNonceState.Unavailable
        }
    }

    suspend fun recordSigned(
        userWalletId: UserWalletId,
        request: BankWithdrawSendRequest,
        unexecuted: BankWithdrawAttempt?,
        message: GaslessSignedMessage,
    ): BankWithdrawAttempt {
        if (unexecuted != null) {
            require(message.executorNonce == unexecuted.executorNonce) {
                "Resend is signed with another executor nonce"
            }
            require(message.sourceAddress.equals(unexecuted.accountAddress, ignoreCase = true)) {
                "Resend is signed by another account"
            }
        }
        val attempt = BankWithdrawAttempt(
            id = unexecuted?.id ?: UUID.randomUUID().toString(),
            productInstanceId = request.productInstanceId,
            idempotencyKey = request.idempotencyKey,
            rail = request.rail,
            bankAccountId = request.bankAccountId,
            isRecipientSaved = request.isRecipientSaved,
            depositAddress = request.depositAddress,
            amount = request.amount,
            fee = request.fee,
            accountAddress = message.sourceAddress,
            executorNonce = message.executorNonce,
            eip712Hash = message.eip712Hash,
            signedAtMillis = currentTimeProvider.nowMillis(),
            txHash = null,
            competingTxHashes = competingTxHashesFor(userWalletId, unexecuted, message),
            isOutcomeReported = false,
        )
        store.save(userWalletId, attempt)
        logger.i(
            "Bank withdraw attempt ${attempt.id} of ${attempt.amount} to ${attempt.depositAddress} " +
                "signed with executor nonce ${attempt.executorNonce}, hash ${attempt.eip712Hash}",
            shouldSanitize = false,
        )
        return attempt
    }

    suspend fun markAccepted(userWalletId: UserWalletId, attempt: BankWithdrawAttempt, txHash: String) {
        runSuspendCatching {
            store.save(userWalletId, attempt.copy(txHash = txHash, isOutcomeReported = false))
            val ofAccount = store.getAll(userWalletId)
                .filter { it.id != attempt.id && it.accountAddress.equals(attempt.accountAddress, ignoreCase = true) }
            ofAccount.filter { !it.isAcceptedByRelayer && it.executorNonce == attempt.executorNonce }
                .forEach { store.save(userWalletId, it.copy(competingTxHashes = it.competingTxHashes + txHash)) }
            val settled = ofAccount.filter { it.isOutcomeReported && it.executorNonce < attempt.executorNonce }
            if (settled.isNotEmpty()) store.remove(userWalletId, settled.map { it.id }.toSet())
        }.onFailure { logger.e("Bank withdraw attempt ${attempt.id} is sent as $txHash but not marked accepted", it) }
    }

    suspend fun markSeen(userWalletId: UserWalletId, shown: List<BankWithdrawAttempt>) {
        if (shown.isEmpty()) return
        runSuspendCatching {
            store.getAll(userWalletId)
                .filter { stored -> shown.any { it.id == stored.id && it.eip712Hash == stored.eip712Hash } }
                .forEach { store.save(userWalletId, it.copy(isOutcomeReported = true)) }
        }.onFailure { cause ->
            logger.e("Bank withdraw attempts ${shown.map { it.id }} cannot be marked as seen", cause)
        }
    }

    private suspend fun competingTxHashesFor(
        userWalletId: UserWalletId,
        unexecuted: BankWithdrawAttempt?,
        message: GaslessSignedMessage,
    ): List<String> {
        val sentWithSameNonce = store.getAll(userWalletId)
            .filter { other ->
                other.id != unexecuted?.id &&
                    other.accountAddress.equals(message.sourceAddress, ignoreCase = true) &&
                    other.executorNonce == message.executorNonce
            }
            .flatMap { other -> other.competingTxHashes + listOfNotNull(other.txHash) }
        val ownEarlier = unexecuted?.competingTxHashes.orEmpty() + listOfNotNull(unexecuted?.txHash)
        return (ownEarlier + sentWithSameNonce).distinct()
    }

    suspend fun discard(userWalletId: UserWalletId, attempt: BankWithdrawAttempt) {
        runSuspendCatching {
            val stored = store.getAll(userWalletId).firstOrNull { it.id == attempt.id }
            if (stored?.eip712Hash == attempt.eip712Hash) store.remove(userWalletId, setOf(attempt.id))
        }.onFailure { logger.e("Bank withdraw attempt ${attempt.id} cannot be removed", it) }
    }

    suspend fun restore(
        userWalletId: UserWalletId,
        replaced: BankWithdrawAttempt,
        refused: BankWithdrawAttempt,
    ): BankWithdrawAttempt {
        val restored = replaced.copy(competingTxHashes = refused.competingTxHashes - setOfNotNull(replaced.txHash))
        return runSuspendCatching { store.save(userWalletId, restored) }
            .fold(
                onSuccess = { restored },
                onFailure = { cause ->
                    logger.e("Bank withdraw attempt ${replaced.id} cannot be restored", cause)
                    refused
                },
            )
    }

    private suspend fun remove(userWalletId: UserWalletId, attempts: List<BankWithdrawAttempt>) {
        if (attempts.isEmpty()) return
        val ids = attempts.map { it.id }.toSet()
        runSuspendCatching { store.remove(userWalletId, ids) }
            .onFailure { logger.e("Bank withdraw attempts $ids cannot be removed", it) }
    }

    private fun BankWithdrawAttempt.isFor(request: BankWithdrawSendRequest): Boolean =
        productInstanceId == request.productInstanceId &&
            (depositAddress.equals(request.depositAddress, ignoreCase = true) || bankAccountId == request.bankAccountId)

    private companion object {
        val logger = TangemLogger.withTag("BankWithdrawAttempts")
        val ACCEPTED_SEND_MINING_WAIT = 1.hours
    }
}

internal data class BankWithdrawSendRequest(
    val productInstanceId: String,
    val idempotencyKey: String,
    val rail: BankRail,
    val isRecipientSaved: Boolean,
    val bankAccountId: String,
    val depositAddress: String,
    val amount: BigDecimal,
    val fee: BigDecimal,
)

internal sealed interface PendingWithdrawAttempt {

    data object None : PendingWithdrawAttempt

    data class Unexecuted(val attempt: BankWithdrawAttempt) : PendingWithdrawAttempt

    data class Unseen(val attempts: List<BankWithdrawAttempt>) : PendingWithdrawAttempt

    data object Unresolved : PendingWithdrawAttempt

    data object Unavailable : PendingWithdrawAttempt
}

internal enum class ExecutorNonceState { Unchanged, Moved, Unavailable }