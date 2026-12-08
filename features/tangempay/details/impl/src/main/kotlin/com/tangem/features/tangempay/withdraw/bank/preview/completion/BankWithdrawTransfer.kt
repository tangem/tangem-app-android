package com.tangem.features.tangempay.withdraw.bank.preview.completion

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransfer
import com.tangem.features.tangempay.withdraw.bank.model.MoneyAccountTransferError
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import javax.inject.Inject

internal class BankWithdrawTransfer @Inject constructor(
    private val moneyAccountTransfer: MoneyAccountTransfer,
    private val attempts: BankWithdrawAttempts,
) {

    suspend fun send(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        request: BankWithdrawSendRequest,
        maxNetworkFee: BigDecimal,
        onSigned: suspend () -> Unit = {},
    ): BankWithdrawSendResult {
        val pending = attempts.resolvePending(userWalletId = userWalletId, network = token.network, request = request)
        val result = when (pending) {
            PendingWithdrawAttempt.Unresolved -> BankWithdrawSendResult.EarlierSendUnresolved()
            is PendingWithdrawAttempt.Unseen -> BankWithdrawSendResult.EarlierSendUnresolved(unseen = pending.attempts)
            PendingWithdrawAttempt.Unavailable -> BankWithdrawSendResult.NotSent
            PendingWithdrawAttempt.None,
            is PendingWithdrawAttempt.Unexecuted,
            -> sendSigned(
                userWalletId = userWalletId,
                token = token,
                request = request,
                maxNetworkFee = maxNetworkFee,
                unexecuted = (pending as? PendingWithdrawAttempt.Unexecuted)?.attempt,
                onSigned = onSigned,
            )
        }
        currentCoroutineContext().ensureActive()
        return result
    }

    @Suppress("LongParameterList")
    private suspend fun sendSigned(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        request: BankWithdrawSendRequest,
        maxNetworkFee: BigDecimal,
        unexecuted: BankWithdrawAttempt?,
        onSigned: suspend () -> Unit,
    ): BankWithdrawSendResult {
        var signed: BankWithdrawAttempt? = null
        val sent = moneyAccountTransfer.send(
            userWalletId = userWalletId,
            token = token,
            amount = request.amount,
            destination = request.depositAddress,
            maxNetworkFee = maxNetworkFee,
            executorNonce = unexecuted?.executorNonce,
            onSigned = { message ->
                signed = attempts.recordSigned(
                    userWalletId = userWalletId,
                    request = request,
                    unexecuted = unexecuted,
                    message = message,
                )
                onSigned()
            },
        )
        return withContext(NonCancellable) {
            sent.fold(
                ifLeft = { error ->
                    val refused = signed.takeIf { error == MoneyAccountTransferError.NotSent }
                    if (refused == null) {
                        error.toResult()
                    } else {
                        onSignedSendRefused(
                            userWalletId = userWalletId,
                            token = token,
                            refused = refused,
                            unexecuted = unexecuted,
                        )
                    }
                },
                ifRight = { txHash ->
                    val accepted = signed?.copy(txHash = txHash)
                    signed?.let { attempts.markAccepted(userWalletId = userWalletId, attempt = it, txHash = txHash) }
                    BankWithdrawSendResult.Sent(accepted = accepted)
                },
            )
        }
    }

    private suspend fun onSignedSendRefused(
        userWalletId: UserWalletId,
        token: CryptoCurrency.Token,
        refused: BankWithdrawAttempt,
        unexecuted: BankWithdrawAttempt?,
    ): BankWithdrawSendResult {
        val kept = if (unexecuted == null) {
            refused
        } else {
            attempts.restore(userWalletId = userWalletId, replaced = unexecuted, refused = refused)
        }
        val nonceState = attempts.readNonceState(userWalletId = userWalletId, network = token.network, attempt = kept)
        return when (nonceState) {
            ExecutorNonceState.Unchanged -> {
                if (unexecuted == null) attempts.discard(userWalletId, kept)
                BankWithdrawSendResult.NotSent
            }
            ExecutorNonceState.Unavailable -> BankWithdrawSendResult.NotSent
            ExecutorNonceState.Moved -> {
                val isOutcomeKnown = kept.isOutcomeReported ||
                    attempts.isSuperseded(userWalletId = userWalletId, network = token.network, attempt = kept)
                if (isOutcomeKnown) {
                    attempts.discard(userWalletId, kept)
                    BankWithdrawSendResult.NotSent
                } else {
                    BankWithdrawSendResult.EarlierSendUnresolved(unseen = listOf(kept))
                }
            }
        }
    }

    suspend fun acknowledge(userWalletId: UserWalletId, shown: List<BankWithdrawAttempt>) {
        attempts.markSeen(userWalletId = userWalletId, shown = shown)
    }

    private fun MoneyAccountTransferError.toResult(): BankWithdrawSendResult = when (this) {
        MoneyAccountTransferError.Cancelled -> BankWithdrawSendResult.Cancelled
        MoneyAccountTransferError.NotSent -> BankWithdrawSendResult.NotSent
        MoneyAccountTransferError.OutcomeUnknown -> BankWithdrawSendResult.OutcomeUnknown
        is MoneyAccountTransferError.NetworkFeeIncreased -> BankWithdrawSendResult.NetworkFeeIncreased(networkFee)
    }
}

internal sealed interface BankWithdrawSendResult {

    data class Sent(val accepted: BankWithdrawAttempt?) : BankWithdrawSendResult

    data object Cancelled : BankWithdrawSendResult

    data object NotSent : BankWithdrawSendResult

    data object OutcomeUnknown : BankWithdrawSendResult

    data class EarlierSendUnresolved(val unseen: List<BankWithdrawAttempt> = emptyList()) : BankWithdrawSendResult

    data class NetworkFeeIncreased(val networkFee: BigDecimal) : BankWithdrawSendResult
}