package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import arrow.core.raise.ensureNotNull
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketBridgeRepository
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketWithdrawRepository
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.amount.PredictionCollateralAmount
import com.tangem.domain.polymarket.model.PolymarketSigningError
import com.tangem.domain.polymarket.model.PredictionTransferCallCodec
import com.tangem.domain.polymarket.model.PredictionWithdrawError
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalReceipt
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import com.tangem.domain.polymarket.model.PreparedPredictionWithdrawal
import com.tangem.domain.polymarket.signing.PolymarketApprovalsPayload
import com.tangem.domain.polymarket.signing.PolymarketRelayerDeadline
import com.tangem.domain.polymarket.signing.PolymarketTypedDataSigner
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import java.math.BigDecimal
import java.time.Clock

sealed interface PredictionWithdrawalFailure {

    data object AlreadyInFlight : PredictionWithdrawalFailure

    data object NothingToResend : PredictionWithdrawalFailure

    data object AmountRejected : PredictionWithdrawalFailure

    data object CalldataMismatch : PredictionWithdrawalFailure

    data object AddressUnavailable : PredictionWithdrawalFailure

    data object NonceUnavailable : PredictionWithdrawalFailure

    data class WalletBusy(val by: PolymarketDepositWalletLock.Busy) : PredictionWithdrawalFailure

    data class SigningFailed(val error: PolymarketSigningError) : PredictionWithdrawalFailure

    data object Expired : PredictionWithdrawalFailure

    data class Rejected(val error: PredictionWithdrawError) : PredictionWithdrawalFailure

    data object Unconfirmed : PredictionWithdrawalFailure

    data class PersistenceFailed(val cause: Throwable) : PredictionWithdrawalFailure
}

enum class PredictionWithdrawalOutcome {
    SENT,
    IN_FLIGHT,
}

@Suppress("LongParameterList")
class SubmitPredictionWithdrawalInteractor(
    private val bridgeRepository: PolymarketBridgeRepository,
    private val withdrawRepository: PolymarketWithdrawRepository,
    private val polymarketRepository: PolymarketRepository,
    private val signer: PolymarketTypedDataSigner,
    private val store: PredictionWithdrawalStore,
    private val codec: PredictionTransferCallCodec,
    private val depositWalletLock: PolymarketDepositWalletLock,
    private val walletRelinker: PolymarketWalletRelinker,
    private val clock: Clock = Clock.systemUTC(),
) {

    suspend fun withdraw(params: Params): Either<PredictionWithdrawalFailure, PredictionWithdrawalOutcome> {
        val submitted = prepare(params).flatMap { prepared -> confirmOnceLinked(prepared) }
        return when (submitted.leftOrNull()) {
            PredictionWithdrawalFailure.AlreadyInFlight -> resendInFlight(params.userWalletId, params.walletId)
            PredictionWithdrawalFailure.Unconfirmed -> {
                TangemLogger.i("The resent prediction withdrawal is unconfirmed, it stays in flight")
                PredictionWithdrawalOutcome.IN_FLIGHT.right()
            }
            else -> submitted.map { PredictionWithdrawalOutcome.SENT }
        }
    }

    private suspend fun confirmOnceLinked(
        prepared: PreparedPredictionWithdrawal,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> {
        val confirmed = confirm(prepared)
        if (!confirmed.isRefusedAsUnlinked()) return confirmed

        val result = resendOnceLinked(
            userWalletId = prepared.userWalletId,
            walletId = prepared.walletId,
            refused = confirmed,
            followsRefusal = true,
        )
        if (result.isRefusedAsUnlinked()) {
            discardUnsent(prepared).onLeft { TangemLogger.e("The unlinked withdrawal was not discarded: $it") }
        }
        return result
    }

    private suspend fun resendInFlight(
        userWalletId: UserWalletId,
        walletId: String,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalOutcome> {
        TangemLogger.i("A prediction withdrawal is already in flight, resending it if unacknowledged")
        val resent = resendOnceLinked(
            userWalletId = userWalletId,
            walletId = walletId,
            refused = resendUnacknowledged(userWalletId = userWalletId, walletId = walletId),
            followsRefusal = false,
        )
        val notResent = resent.leftOrNull() ?: return PredictionWithdrawalOutcome.IN_FLIGHT.right()

        val refusal = (notResent as? PredictionWithdrawalFailure.Rejected)?.error
        if (refusal?.recordedNothing() == true) {
            TangemLogger.e("The prediction withdrawal in flight was refused: $refusal")
            return notResent.left()
        }
        if (notResent != PredictionWithdrawalFailure.NothingToResend) {
            TangemLogger.e("The prediction withdrawal in flight was not resent: $notResent")
        }
        return PredictionWithdrawalOutcome.IN_FLIGHT.right()
    }

    private suspend fun resendOnceLinked(
        userWalletId: UserWalletId,
        walletId: String,
        refused: Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt>,
        followsRefusal: Boolean,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> {
        if (!refused.isRefusedAsUnlinked() || !walletRelinker.relink(userWalletId)) return refused

        return resend(userWalletId = userWalletId, walletId = walletId, followsRefusal = followsRefusal)
            .also { resent -> if (resent.isRefusedAsUnlinked()) walletRelinker.stopAsking(userWalletId) }
    }

    private fun Either<PredictionWithdrawalFailure, *>.isRefusedAsUnlinked(): Boolean =
        leftOrNull() == PredictionWithdrawalFailure.Rejected(PredictionWithdrawError.WalletNotAuthorized)

    /**
     * @return a withdrawal that is built and read back but not yet signed; [PreparedPredictionWithdrawal.decoded]
     * holds the recipient and amount as read out of the calldata
     */
    suspend fun prepare(params: Params): Either<PredictionWithdrawalFailure, PreparedPredictionWithdrawal> = either {
        ensure(readStoredRecord(params.userWalletId)?.takeUnless { it.isAbandoned(clock.millis()) } == null) {
            PredictionWithdrawalFailure.AlreadyInFlight
        }

        val amountBaseUnits = PredictionCollateralAmount.toBaseUnits(params.amount)
            .getOrNull() ?: raise(PredictionWithdrawalFailure.AmountRejected)

        val bridgeAddress = bridgeRepository.createWithdrawAddress(
            walletId = params.walletId,
            depositWalletAddress = params.depositWalletAddress,
            toChainId = params.toChainId,
            toTokenAddress = params.toTokenAddress,
            recipientAddress = params.recipientAddress,
        ).getOrNull() ?: raise(PredictionWithdrawalFailure.AddressUnavailable)

        val call = codec.build(recipient = bridgeAddress, amountBaseUnits = amountBaseUnits)
        val decoded = codec.decode(call)
        ensureNotNull(decoded) { PredictionWithdrawalFailure.CalldataMismatch }
        ensure(decoded.recipient.equals(bridgeAddress, ignoreCase = true)) {
            PredictionWithdrawalFailure.CalldataMismatch
        }
        ensure(decoded.amountBaseUnits == amountBaseUnits) { PredictionWithdrawalFailure.CalldataMismatch }

        PreparedPredictionWithdrawal(
            userWalletId = params.userWalletId,
            walletId = params.walletId,
            ownerAddress = params.ownerAddress,
            depositWalletAddress = params.depositWalletAddress,
            deadline = PolymarketRelayerDeadline.fromNow(),
            call = call,
            decoded = decoded,
        )
    }

    /**
     * @return the receipt of the accepted batch; the signed batch is persisted before it is submitted, so a
     * crash in between leaves a record [resend] can pick up
     */
    suspend fun confirm(
        prepared: PreparedPredictionWithdrawal,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> =
        depositWalletLock.withBatchOrBusy(prepared.userWalletId) { confirmLocked(prepared) }
            .getOrElse(::walletBusy)

    private suspend fun confirmLocked(
        prepared: PreparedPredictionWithdrawal,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> = either {
        ensure(!PolymarketRelayerDeadline.isExpired(prepared.deadline)) { PredictionWithdrawalFailure.Expired }
        ensure(readRecordLocked(prepared.userWalletId) == null) { PredictionWithdrawalFailure.AlreadyInFlight }

        val nonce = polymarketRepository.getRelayerNonce(prepared.ownerAddress)
            .getOrNull()
            ?.toString()
            ?: raise(PredictionWithdrawalFailure.NonceUnavailable)

        val signature = signer.signRelayedBatch(
            userWalletId = prepared.userWalletId,
            payload = PolymarketApprovalsPayload(
                depositWalletAddress = prepared.depositWalletAddress,
                nonce = nonce,
                deadline = prepared.deadline,
                calls = listOf(prepared.call),
            ),
        ).getOrElse { raise(PredictionWithdrawalFailure.SigningFailed(it)) }

        val batch = PredictionWithdrawalBatch(
            ownerAddress = prepared.ownerAddress,
            depositWalletAddress = prepared.depositWalletAddress,
            nonce = nonce,
            deadline = prepared.deadline,
            call = prepared.call,
            signature = signature,
        )

        runSuspendCatching {
            store.save(prepared.userWalletId, PredictionWithdrawalRecord(batch = batch, transactionId = null))
        }.getOrElse { raise(PredictionWithdrawalFailure.PersistenceFailed(it)) }

        send(userWalletId = prepared.userWalletId, walletId = prepared.walletId, batch = batch, isResend = false)
    }

    /** @return the receipt for the persisted batch, submitted again as signed, with no new signature or nonce */
    suspend fun resend(
        userWalletId: UserWalletId,
        walletId: String,
        followsRefusal: Boolean = false,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> = resendRecorded(
        userWalletId = userWalletId,
        walletId = walletId,
        isUnacknowledgedOnly = false,
        followsRefusal = followsRefusal,
    )

    suspend fun resendUnacknowledged(
        userWalletId: UserWalletId,
        walletId: String,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> = resendRecorded(
        userWalletId = userWalletId,
        walletId = walletId,
        isUnacknowledgedOnly = true,
        followsRefusal = false,
    )

    private suspend fun resendRecorded(
        userWalletId: UserWalletId,
        walletId: String,
        isUnacknowledgedOnly: Boolean,
        followsRefusal: Boolean,
    ): Either<PredictionWithdrawalFailure, PredictionWithdrawalReceipt> =
        depositWalletLock.withBatchOrBusy(userWalletId, isOwnWithdrawal = true) {
            either {
                val record = readRecordLocked(userWalletId) ?: raise(PredictionWithdrawalFailure.NothingToResend)
                ensure(!isUnacknowledgedOnly || record.transactionId == null) {
                    PredictionWithdrawalFailure.NothingToResend
                }
                ensure(record.transactionId != null || !record.isPastDeadline()) {
                    PredictionWithdrawalFailure.Expired
                }

                send(userWalletId = userWalletId, walletId = walletId, batch = record.batch, isResend = !followsRefusal)
            }
        }.getOrElse(::walletBusy)

    suspend fun discardUnsent(prepared: PreparedPredictionWithdrawal): Either<PredictionWithdrawalFailure, Unit> =
        depositWalletLock.withBatchOrBusy(prepared.userWalletId, isOwnWithdrawal = true) {
            either {
                val userWalletId = prepared.userWalletId
                val record = readStoredRecord(userWalletId)
                val isOwnUnsentBatch = record?.transactionId == null && record?.batch?.isSignedFrom(prepared) == true
                if (record == null || !isOwnUnsentBatch) return@either

                runSuspendCatching { store.clearBatch(userWalletId, record.batch) }
                    .getOrElse { raise(PredictionWithdrawalFailure.PersistenceFailed(it)) }
                TangemLogger.i("The unsent withdrawal was discarded")
            }
        }.getOrElse(::walletBusy)

    private fun PredictionWithdrawalBatch.isSignedFrom(prepared: PreparedPredictionWithdrawal): Boolean =
        ownerAddress == prepared.ownerAddress && deadline == prepared.deadline && call == prepared.call

    private fun PredictionWithdrawalRecord.isPastDeadline(): Boolean =
        PolymarketRelayerDeadline.isExpired(deadline = batch.deadline, nowMillis = clock.millis())

    private fun walletBusy(by: PolymarketDepositWalletLock.Busy): Either<PredictionWithdrawalFailure, Nothing> {
        TangemLogger.i("Polymarket withdrawal refused: the deposit wallet is held by $by")
        return when (by) {
            PolymarketDepositWalletLock.Busy.WITHDRAWAL -> PredictionWithdrawalFailure.AlreadyInFlight
            else -> PredictionWithdrawalFailure.WalletBusy(by)
        }.left()
    }

    private suspend fun Raise<PredictionWithdrawalFailure>.send(
        userWalletId: UserWalletId,
        walletId: String,
        batch: PredictionWithdrawalBatch,
        isResend: Boolean,
    ): PredictionWithdrawalReceipt {
        val first = withdrawRepository.submit(walletId = walletId, batch = batch)
        val wasUnanswered = first.leftOrNull() == PredictionWithdrawError.Network
        val submitted = if (wasUnanswered) withdrawRepository.submit(walletId = walletId, batch = batch) else first
        val receipt = submitted.getOrElse { error ->
            if (isResend || wasUnanswered) {
                raise(failureOfResend(userWalletId = userWalletId, error = error, wasUnanswered = wasUnanswered))
            }
            if (error.recordedNothing()) clearRecord(userWalletId)
            raise(PredictionWithdrawalFailure.Rejected(error))
        }

        runSuspendCatching {
            store.save(userWalletId, PredictionWithdrawalRecord(batch = batch, transactionId = receipt.transactionId))
        }.onFailure { TangemLogger.e("Failed to record the accepted withdrawal ${receipt.transactionId}", it) }

        return receipt
    }

    private suspend fun failureOfResend(
        userWalletId: UserWalletId,
        error: PredictionWithdrawError,
        wasUnanswered: Boolean,
    ): PredictionWithdrawalFailure = when {
        error is PredictionWithdrawError.NonceTaken || error is PredictionWithdrawError.Conflict -> {
            clearRecord(userWalletId)
            PredictionWithdrawalFailure.Rejected(error)
        }
        error == PredictionWithdrawError.WalletNotAuthorized && !wasUnanswered ->
            PredictionWithdrawalFailure.Rejected(error)
        else -> {
            TangemLogger.e("The resent withdrawal got no usable answer, it may still go through: $error")
            PredictionWithdrawalFailure.Unconfirmed
        }
    }

    private suspend fun Raise<PredictionWithdrawalFailure>.readStoredRecord(
        userWalletId: UserWalletId,
    ): PredictionWithdrawalRecord? = runSuspendCatching { store.get(userWalletId) }
        .getOrElse { raise(PredictionWithdrawalFailure.PersistenceFailed(it)) }

    private suspend fun Raise<PredictionWithdrawalFailure>.readRecordLocked(
        userWalletId: UserWalletId,
    ): PredictionWithdrawalRecord? {
        val record = readStoredRecord(userWalletId)
        if (record == null || !record.isAbandoned(clock.millis())) return record

        TangemLogger.i("The unacknowledged withdrawal passed its deadline and settlement grace, clearing it")
        clearRecord(userWalletId)
        return null
    }

    private suspend fun clearRecord(userWalletId: UserWalletId) {
        runSuspendCatching { store.clear(userWalletId) }
            .onFailure { TangemLogger.e("Failed to clear the withdrawal the relayer did not record", it) }
    }

    data class Params(
        val userWalletId: UserWalletId,
        val walletId: String,
        val ownerAddress: String,
        val depositWalletAddress: String,
        val amount: BigDecimal,
        val toChainId: String,
        val toTokenAddress: String,
        val recipientAddress: String,
    )
}

private fun PredictionWithdrawError.recordedNothing(): Boolean = when (this) {
    is PredictionWithdrawError.RelayerRejected,
    is PredictionWithdrawError.InvalidRequest,
    is PredictionWithdrawError.NonceTaken,
    is PredictionWithdrawError.Conflict,
    PredictionWithdrawError.NoConnection,
    -> true
    PredictionWithdrawError.Unauthorized,
    PredictionWithdrawError.WalletNotAuthorized,
    PredictionWithdrawError.RelayerUnavailable,
    PredictionWithdrawError.NotFound,
    PredictionWithdrawError.Network,
    is PredictionWithdrawError.Unexpected,
    -> false
}