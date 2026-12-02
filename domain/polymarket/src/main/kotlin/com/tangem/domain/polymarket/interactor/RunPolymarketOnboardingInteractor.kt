package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.approval.PolymarketApprovalCalls
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSignedOnboarding
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.sessionkey.PolymarketOnboardingAuthorizationSigning
import com.tangem.domain.polymarket.signing.PolymarketApprovalsPayload
import com.tangem.domain.polymarket.signing.PolymarketClobAuthData
import com.tangem.domain.polymarket.signing.PolymarketRelayerDeadline
import com.tangem.domain.polymarket.signing.PolymarketSignRequest
import com.tangem.domain.polymarket.signing.PolymarketSigningSession
import com.tangem.domain.polymarket.signing.PolymarketTypedPayload
import com.tangem.domain.polymarket.usecase.DeployDepositWalletUseCase
import com.tangem.domain.polymarket.usecase.DeriveApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketRelayerNonceUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketWalletStatusUseCase
import com.tangem.domain.polymarket.usecase.SubmitApprovalsUseCase
import com.tangem.domain.polymarket.usecase.SyncBalanceAllowanceUseCase
import com.tangem.domain.polymarket.usecase.isDefiniteRefusal
import com.tangem.domain.polymarket.usecase.isRetryable
import com.tangem.domain.polymarket.usecase.isTransientPollFailure
import com.tangem.domain.polymarket.usecase.toOnboardingError
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigInteger
import kotlin.time.Duration.Companion.milliseconds

/**
 * Drives a Polymarket onboarding run to completion, resuming from the status the backend currently reports.
 * The user is asked once per run — deriving the owner key and signing share one session; this use case never
 * asks for a second signature, it reports a retryable failure and lets the caller start a new run.
 *
 * The run has no deadline of its own. While the backend reports a non-terminal status the poll continues; the
 * only way it stops waiting is a terminal status, a non-network error, or repeated network failures.
 *
 * Fast trading asked for with the run is authorized in the same session: the session key authorization is signed
 * for the nonce the wallet is expected to have once it is ready to trade and handed back in `Ready`, unsent, if
 * that nonce did come next. A failure to prepare it leaves the run as it would be without fast trading; the one
 * thing it adds is a signature to a run that had nothing else to sign.
 */
@Suppress("LongParameterList", "LargeClass")
class RunPolymarketOnboardingInteractor(
    private val signingSession: PolymarketSigningSession,
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
    private val getWalletStatus: GetPolymarketWalletStatusUseCase,
    private val getRelayerNonce: GetPolymarketRelayerNonceUseCase,
    private val deployDepositWallet: DeployDepositWalletUseCase,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val deriveApiCredentials: DeriveApiCredentialsUseCase,
    private val submitApprovals: SubmitApprovalsUseCase,
    private val syncBalanceAllowance: SyncBalanceAllowanceUseCase,
    private val polymarketOnboardedStore: PolymarketOnboardedStore,
    private val predictionAccountStatusFetcher: PredictionAccountStatusFetcher,
    private val fastTradingSigning: PolymarketOnboardingAuthorizationSigning,
    private val walletRelinker: PolymarketWalletRelinker,
    private val depositWalletLock: PolymarketDepositWalletLock,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    private val approvalsSender = OnceLinkedApprovalsSender(
        submitApprovals = submitApprovals,
        getWalletStatus = getWalletStatus,
        walletRelinker = walletRelinker,
        depositWalletLock = depositWalletLock,
        nowMillis = nowMillis,
    )

    operator fun invoke(
        userWalletId: UserWalletId,
        isFastTradingRequested: Boolean = false,
    ): Flow<PolymarketOnboardingProgress> = flow {
        emit(PolymarketOnboardingProgress.AwaitingSignature)
        val credentials = getApiCredentials(userWalletId)
        val wasOnboarded = polymarketOnboardedStore.isOnboardedSync(userWalletId)
        val canRelayBatch = isFastTradingRequested || !wasOnboarded
        if (canRelayBatch) step { ensureWalletTakesBatch(userWalletId) } ?: return@flow
        // The key's address goes into the signed call, so the key exists before the session opens.
        val fastTradingDevice = if (isFastTradingRequested) fastTradingSigning.device(userWalletId) else null
        val session = signingSession
            .run(userWalletId) { ownerAddress ->
                prepareInSession(
                    userWalletId = userWalletId,
                    ownerAddress = ownerAddress,
                    credentials = credentials,
                    isFreshAccountLikely = credentials == null && !wasOnboarded,
                    fastTradingDevice = fastTradingDevice,
                )
            }
            .mapLeft { it.toOnboardingError() }
        val outcome = step { session.flatMap { signed -> signed.value.map { it.toOutcome(signed.signatures) } } }
            ?: return@flow
        fastTradingSigning.handingOver(downstream = this, isFastTradingRequested, outcome.fastTrading)
            .continueAfterSession(outcome = outcome, wasOnboarded = wasOnboarded)
    }.onEach { progress -> logProgress(progress) }
        .catch { throwable ->
            TangemLogger.e("Onboarding run failed", throwable)
            emit(PolymarketOnboardingProgress.Failed(error = PolymarketOnboardingError.Unknown, isRetryable = true))
        }

    private suspend fun ensureWalletTakesBatch(userWalletId: UserWalletId): Either<PolymarketOnboardingError, Unit> {
        val by = depositWalletLock.batchRefusal(userWalletId, replacing = PolymarketDepositWalletLock.Busy.APPROVALS)
            ?: return Unit.right()
        return PolymarketOnboardingError.WalletBusy(by).left()
    }

    private fun logProgress(progress: PolymarketOnboardingProgress) {
        if (progress is PolymarketOnboardingProgress.Failed) {
            TangemLogger.e("Onboarding progress: $progress")
        } else {
            TangemLogger.i("Onboarding progress: $progress")
        }
    }

    private suspend fun prepareInSession(
        userWalletId: UserWalletId,
        ownerAddress: String,
        credentials: PolymarketApiCredentials?,
        isFreshAccountLikely: Boolean,
        fastTradingDevice: PolymarketOnboardingAuthorizationSigning.Device?,
    ): PolymarketSignRequest<Either<PolymarketOnboardingError, Prepared>> {
        val prepared = prepare(
            userWalletId = userWalletId,
            ownerAddress = ownerAddress,
            credentials = credentials,
            isFreshAccountLikely = isFreshAccountLikely,
            fastTradingDevice = fastTradingDevice,
        )
        val payloads = (prepared.getOrNull() as? Prepared.ToSign)?.payloads.orEmpty()
        return PolymarketSignRequest(value = prepared, payloads = payloads)
    }

    private suspend fun prepare(
        userWalletId: UserWalletId,
        ownerAddress: String,
        credentials: PolymarketApiCredentials?,
        isFreshAccountLikely: Boolean,
        fastTradingDevice: PolymarketOnboardingAuthorizationSigning.Device?,
    ): Either<PolymarketOnboardingError, Prepared> = either {
        val addresses = deriveAddresses.fromOwner(userWalletId, ownerAddress).bind()
        val (entry, nonce) = withTimeoutOrNull(NETWORK_IN_SESSION_TIMEOUT_MILLIS) {
            readBeforeSigning(addresses = addresses, isNonceReadAhead = isFreshAccountLikely)
        }
            .let { it ?: PolymarketOnboardingError.Network.left() }
            .bind()

        val fastTrading = fastTradingDevice?.draft(addresses, entry, approvalsNonce = nonce)
        if (credentials != null && !entry.owesApprovals() && fastTrading == null) {
            return@either Prepared.NothingToSign(addresses = addresses, entry = entry, credentials = credentials)
        }

        val now = nowMillis()
        val clobAuth = PolymarketClobAuthData(timestamp = (now / MILLIS_IN_SECOND).toString())
            .takeIf { credentials == null }
        val approvals = nonce?.let { relayerNonce ->
            PolymarketApprovalsPayload(
                depositWalletAddress = addresses.depositWalletAddress,
                nonce = relayerNonce.toString(),
                deadline = PolymarketRelayerDeadline.fromNow(now),
                calls = PolymarketApprovalCalls.build(),
            )
        }
        Prepared.ToSign(
            addresses = addresses,
            entry = entry,
            credentials = credentials,
            clobAuth = clobAuth,
            approvals = approvals,
            fastTrading = fastTrading,
        )
    }

    private fun Prepared.toOutcome(signatures: List<String>): SessionOutcome = when (this) {
        is Prepared.NothingToSign -> SessionOutcome.NothingToSign(
            addresses = addresses,
            entry = entry,
            credentials = credentials,
        )
        is Prepared.ToSign -> {
            val ordered = signatures.iterator()
            SessionOutcome.Signed(
                addresses = addresses,
                entry = entry,
                credentials = credentials,
                signed = PolymarketSignedOnboarding(
                    clobAuth = clobAuth?.let { data ->
                        PolymarketSignedOnboarding.SignedClobAuth(ordered.next(), data.timestamp)
                    },
                    approvals = approvals?.let { batch ->
                        PolymarketSignedOnboarding.SignedApprovals(batch, ordered.next())
                    },
                ),
                fastTrading = fastTrading?.signed(addresses, ordered.next()),
            )
        }
    }

    private suspend fun readBeforeSigning(
        addresses: PolymarketAddresses,
        isNonceReadAhead: Boolean,
    ): Either<PolymarketOnboardingError, Pair<PolymarketWalletStatus, BigInteger?>> = coroutineScope {
        val nonceAhead = if (isNonceReadAhead) async { getRelayerNonce(addresses) } else null
        try {
            either {
                val entry = getWalletStatus(addresses).bind().status
                val nonce = if (entry.owesApprovals()) {
                    (nonceAhead?.await() ?: getRelayerNonce(addresses)).bind()
                } else {
                    null
                }
                entry to nonce
            }
        } finally {
            nonceAhead?.cancel()
        }
    }

    private suspend fun FlowCollector<PolymarketOnboardingProgress>.continueAfterSession(
        outcome: SessionOutcome,
        wasOnboarded: Boolean,
    ) {
        val isNewAccount = outcome.entry != PolymarketWalletStatus.READY_TO_TRADE && !wasOnboarded
        when (outcome) {
            is SessionOutcome.NothingToSign -> {
                val (addresses, entry, credentials) = outcome
                awaitStatus(addresses, PolymarketWalletStatus.READY_TO_TRADE, from = entry) ?: return
                finish(addresses, credentials, isNewAccount = isNewAccount)
            }
            is SessionOutcome.Signed -> settleWallet(
                addresses = outcome.addresses,
                entry = outcome.entry,
                signed = outcome.signed,
                credentials = outcome.credentials,
                isNewAccount = isNewAccount,
            )
        }
    }

    private suspend fun FlowCollector<PolymarketOnboardingProgress>.settleWallet(
        addresses: PolymarketAddresses,
        entry: PolymarketWalletStatus,
        signed: PolymarketSignedOnboarding,
        credentials: PolymarketApiCredentials?,
        isNewAccount: Boolean,
    ) {
        var current = entry
        if (current.needsDeploy()) {
            current = step { deployDepositWallet(addresses) } ?: return
            if (reportFailure(current)) return
        }

        val activeCredentials = credentials ?: step {
            val clobAuth = requireNotNull(signed.clobAuth)
            deriveApiCredentials(
                userWalletId = addresses.userWalletId,
                ownerAddress = addresses.ownerAddress,
                l1Signature = clobAuth.l1Signature,
                timestamp = clobAuth.timestamp,
            )
        } ?: return

        var approvalsHold: PolymarketDepositWalletLock.Hold? = null
        if (current.owesApprovals()) {
            if (!current.isDeployComplete()) {
                current = awaitStatus(addresses, PolymarketWalletStatus.DEPLOYED, from = current) ?: return
            }
            val submitted = step { approvalsSender.submitHolding(addresses, requireNotNull(signed.approvals)) }
                ?: return
            current = submitted.status
            approvalsHold = submitted.hold
        }

        try {
            if (reportFailure(current)) return
            awaitStatus(addresses, PolymarketWalletStatus.READY_TO_TRADE, from = current) ?: return
        } finally {
            approvalsHold?.let { hold -> approvalsSender.releaseOnceReady(addresses, hold) }
        }
        finish(addresses, activeCredentials, isNewAccount = isNewAccount)
    }

    private suspend fun FlowCollector<PolymarketOnboardingProgress>.awaitStatus(
        addresses: PolymarketAddresses,
        target: PolymarketWalletStatus,
        from: PolymarketWalletStatus,
    ): PolymarketWalletStatus? {
        if (from == target) return from

        var reported = from
        var consecutiveFailures = 0
        TangemLogger.v("Poll: waiting for $target, from $from")
        emit(PolymarketOnboardingProgress.Working(from))

        while (true) {
            val state = getWalletStatus(addresses).fold(
                ifLeft = { error ->
                    if (!error.isTransientPollFailure()) {
                        emit(PolymarketOnboardingProgress.Failed(error, isRetryable = error.isRetryable()))
                        return null
                    }
                    consecutiveFailures++
                    if (consecutiveFailures > TOLERATED_CONSECUTIVE_POLL_FAILURES) {
                        emit(PolymarketOnboardingProgress.Failed(error, isRetryable = error.isRetryable()))
                        return null
                    }
                    null
                },
                ifRight = { walletState ->
                    consecutiveFailures = 0
                    walletState
                },
            )

            val status = state?.status
            if (status == target) return status
            if (status != null) {
                if (reportFailure(status)) return null
                if (status != reported) {
                    TangemLogger.v("Poll: status changed to $status")
                    emit(PolymarketOnboardingProgress.Working(status))
                    reported = status
                }
            }

            delay(POLL_INTERVAL_MILLIS)
        }
    }

    private suspend fun FlowCollector<PolymarketOnboardingProgress>.reportFailure(
        status: PolymarketWalletStatus,
    ): Boolean {
        val failure = status.toFailure() ?: return false
        emit(PolymarketOnboardingProgress.Failed(error = failure, isRetryable = failure.isRetryable()))
        return true
    }

    private suspend fun FlowCollector<PolymarketOnboardingProgress>.finish(
        addresses: PolymarketAddresses,
        credentials: PolymarketApiCredentials,
        isNewAccount: Boolean,
    ) {
        depositWalletLock.releaseIfHeldBy(addresses.userWalletId, PolymarketDepositWalletLock.Busy.APPROVALS)
        polymarketOnboardedStore.markOnboarded(addresses.userWalletId)
        primeBalanceCache(addresses, credentials)
        refreshAccountStatus(addresses.userWalletId)
        emit(PolymarketOnboardingProgress.Ready(isNewAccount = isNewAccount))
    }

    private suspend fun refreshAccountStatus(userWalletId: UserWalletId) {
        predictionAccountStatusFetcher(PredictionAccountStatusFetcher.Params(userWalletId = userWalletId))
            .onLeft { error -> TangemLogger.e("Prediction account refresh after onboarding failed", error) }
    }

    /** Best-effort refresh of the CLOB's cached balance and allowance; onboarding is complete either way. */
    private suspend fun primeBalanceCache(addresses: PolymarketAddresses, credentials: PolymarketApiCredentials) {
        try {
            syncBalanceAllowance(ownerAddress = addresses.ownerAddress, credentials = credentials)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (ignored: Exception) {
            return
        }
    }

    private suspend fun <T> FlowCollector<PolymarketOnboardingProgress>.step(
        block: suspend () -> Either<PolymarketOnboardingError, T>,
    ): T? = block().fold(
        ifLeft = { error ->
            TangemLogger.e("Onboarding step failed: $error")
            emit(PolymarketOnboardingProgress.Failed(error = error, isRetryable = error.isRetryable()))
            null
        },
        ifRight = { it },
    )

    private fun PolymarketWalletStatus.owesApprovals(): Boolean = when (this) {
        PolymarketWalletStatus.READY_TO_TRADE,
        PolymarketWalletStatus.APPROVALS_IN_PROGRESS,
        -> false
        else -> true
    }

    private fun PolymarketWalletStatus.isDeployComplete(): Boolean =
        this == PolymarketWalletStatus.DEPLOYED || this == PolymarketWalletStatus.APPROVALS_FAILED

    private fun PolymarketWalletStatus.toFailure(): PolymarketOnboardingError? = when (this) {
        PolymarketWalletStatus.DEPLOYMENT_FAILED -> PolymarketOnboardingError.DeploymentFailed
        PolymarketWalletStatus.APPROVALS_FAILED -> PolymarketOnboardingError.ApprovalsFailed
        else -> null
    }

    private sealed interface Prepared {

        data class NothingToSign(
            val addresses: PolymarketAddresses,
            val entry: PolymarketWalletStatus,
            val credentials: PolymarketApiCredentials,
        ) : Prepared

        data class ToSign(
            val addresses: PolymarketAddresses,
            val entry: PolymarketWalletStatus,
            val credentials: PolymarketApiCredentials?,
            val clobAuth: PolymarketClobAuthData?,
            val approvals: PolymarketApprovalsPayload?,
            val fastTrading: PolymarketOnboardingAuthorizationSigning.Draft?,
        ) : Prepared {

            val payloads: List<PolymarketTypedPayload>
                get() = listOfNotNull(
                    clobAuth?.let(PolymarketTypedPayload::ClobAuth),
                    approvals?.let(PolymarketTypedPayload::RelayedBatch),
                    fastTrading?.payload?.let(PolymarketTypedPayload::RelayedBatch),
                )
        }
    }

    private sealed interface SessionOutcome {

        val entry: PolymarketWalletStatus

        val fastTrading: PolymarketOnboardingAuthorizationSigning.SignedAuthorization?
            get() = null

        data class NothingToSign(
            val addresses: PolymarketAddresses,
            override val entry: PolymarketWalletStatus,
            val credentials: PolymarketApiCredentials,
        ) : SessionOutcome

        data class Signed(
            val addresses: PolymarketAddresses,
            override val entry: PolymarketWalletStatus,
            val credentials: PolymarketApiCredentials?,
            val signed: PolymarketSignedOnboarding,
            override val fastTrading: PolymarketOnboardingAuthorizationSigning.SignedAuthorization?,
        ) : SessionOutcome
    }

    private companion object {
        const val POLL_INTERVAL_MILLIS = 2_500L
        const val TOLERATED_CONSECUTIVE_POLL_FAILURES = 3
        const val MILLIS_IN_SECOND = 1000L
        const val NETWORK_IN_SESSION_TIMEOUT_MILLIS = 10_000L
    }
}

private class SubmittedApprovals(val status: PolymarketWalletStatus, val hold: PolymarketDepositWalletLock.Hold)

private class OnceLinkedApprovalsSender(
    private val submitApprovals: SubmitApprovalsUseCase,
    private val getWalletStatus: GetPolymarketWalletStatusUseCase,
    private val walletRelinker: PolymarketWalletRelinker,
    private val depositWalletLock: PolymarketDepositWalletLock,
    private val nowMillis: () -> Long,
) {

    suspend fun submitHolding(
        addresses: PolymarketAddresses,
        approvals: PolymarketSignedOnboarding.SignedApprovals,
    ): Either<PolymarketOnboardingError, SubmittedApprovals> = depositWalletLock
        .withBatchOrBusy(addresses.userWalletId, replacing = PolymarketDepositWalletLock.Busy.APPROVALS) {
            val hold = hold(by = PolymarketDepositWalletLock.Busy.APPROVALS, deadline = approvals.payload.deadline)
            var isAccepted = false
            try {
                submit(addresses, approvals).also { isAccepted = it.isRight() }
            } finally {
                if (!isAccepted) releaseOnceReady(addresses, hold)
            }
                .onLeft { error -> if (error.isDefiniteRefusal()) hold.release() }
                .map { status -> SubmittedApprovals(status = status, hold = hold) }
        }
        .getOrElse { by -> PolymarketOnboardingError.WalletBusy(by).left() }

    fun releaseOnceReady(addresses: PolymarketAddresses, hold: PolymarketDepositWalletLock.Hold) {
        hold.releaseWhen(READY_POLL_INTERVAL) {
            getWalletStatus(addresses).getOrNull()?.status == PolymarketWalletStatus.READY_TO_TRADE
        }
    }

    private suspend fun submit(
        addresses: PolymarketAddresses,
        approvals: PolymarketSignedOnboarding.SignedApprovals,
    ): Either<PolymarketOnboardingError, PolymarketWalletStatus> {
        val userWalletId = addresses.userWalletId
        val submitted = submitApprovals(addresses, approvals)
        if (submitted.leftOrNull() != UNLINKED) return submitted
        if (approvals.isExpired()) return submitted
        if (!walletRelinker.relink(userWalletId) || approvals.isExpired()) return submitted

        TangemLogger.i("Onboarding: sending the signed approvals again after linking the wallet")
        return submitApprovals(addresses, approvals).onLeft {
            if (it == UNLINKED) walletRelinker.stopAsking(userWalletId)
        }
    }

    private fun PolymarketSignedOnboarding.SignedApprovals.isExpired(): Boolean =
        PolymarketRelayerDeadline.isExpired(payload.deadline, nowMillis())

    private companion object {
        val UNLINKED = PolymarketOnboardingError.Wallet(PolymarketWalletError.WalletNotAuthorized)
        val READY_POLL_INTERVAL = 2_500.milliseconds
    }
}