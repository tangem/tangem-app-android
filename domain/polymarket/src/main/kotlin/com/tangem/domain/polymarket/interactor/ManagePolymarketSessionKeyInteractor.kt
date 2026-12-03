package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.NonEmptyList
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.nonEmptyListOf
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketDepositWalletLock
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.PolymarketSessionKeyRepository
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyBatch
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyProgress
import com.tangem.domain.polymarket.model.PolymarketSignedSessionKeyBatches
import com.tangem.domain.polymarket.sessionkey.PolymarketDeviceIdProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorization
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyRelay
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.usecase.DeriveApiCredentialsUseCase
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

@Suppress("LongParameterList")
class ManagePolymarketSessionKeyInteractor(
    private val signBatches: SignPolymarketSessionKeyBatchesInteractor,
    private val sessionKeyRepository: PolymarketSessionKeyRepository,
    private val polymarketRepository: PolymarketRepository,
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val deviceIdProvider: PolymarketDeviceIdProvider,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val deriveApiCredentials: DeriveApiCredentialsUseCase,
    private val depositWalletLock: PolymarketDepositWalletLock,
    private val pendingAuthorizations: PolymarketPendingAuthorizationStore,
    private val walletRelinker: PolymarketWalletRelinker,
    private val clock: Clock = Clock.systemUTC(),
) {

    private val relay = PolymarketSessionKeyRelay(sessionKeyRepository, polymarketRepository, clock)
    private val submitter = PolymarketSessionKeySubmitter(
        relay = relay,
        sessionCredentialsProvider = sessionCredentialsProvider,
        tradingStore = tradingStore,
        getApiCredentials = getApiCredentials,
        clock = clock,
    )
    private val renewal = PolymarketSessionKeyRenewal(
        submitter = submitter,
        polymarketRepository = polymarketRepository,
        pendingAuthorizations = pendingAuthorizations,
        clock = clock,
    )
    private val walletsInOperation: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()

    /**
     * @param replacesSessionKeyAddress the `ACTIVE` key of this device that Polymarket no longer lists
     */
    fun enable(
        userWalletId: UserWalletId,
        replacesSessionKeyAddress: String? = null,
    ): Flow<PolymarketSessionKeyProgress> = operation(userWalletId, canAskToLink = true) {
        val sessionKeyAddress = sessionKeyStore.getOrCreate(userWalletId)
            .mapLeft(PolymarketSessionKeyLifecycleError::Failed)
            .bind()
        enableWith(userWalletId, authorizeBatch(sessionKeyAddress, replacesSessionKeyAddress))
    }

    fun enableSigned(
        userWalletId: UserWalletId,
        authorization: PolymarketSessionKeyAuthorization,
    ): Flow<PolymarketSessionKeyProgress> = operation(userWalletId) {
        val held = depositWalletLock.withSessionKeyOperation(userWalletId) {
            ensureStillSendable(userWalletId, authorization)
            sendHolding(section = this, deadline = authorization.deadline) {
                with(submitter) { sendAuthorization(userWalletId = userWalletId, authorization = authorization) }
            }
        }.getOrElse { operationInProgress(it) }
        awaitActiveHeld(userWalletId, held)
    }

    fun renew(userWalletId: UserWalletId): Flow<PolymarketSessionKeyProgress> = operation(
        userWalletId = userWalletId,
        canAskToLink = true,
    ) {
        val sessionKeyAddress = sessionKeyStore.heldAddress(userWalletId)
            ?: raise(PolymarketSessionKeyLifecycleError.KeyMissing)
        revokeThenAuthorize(
            userWalletId = userWalletId,
            revokedAddress = sessionKeyAddress,
            authorize = authorizeBatch(sessionKeyAddress = sessionKeyAddress),
            purpose = PolymarketPendingAuthorization.Purpose.EXTEND,
        )
    }

    fun replace(
        userWalletId: UserWalletId,
        replacement: PolymarketSessionKeyDeviceState.Replace,
    ): Flow<PolymarketSessionKeyProgress> = operation(userWalletId, canAskToLink = true) {
        val sessionKeyAddress = sessionKeyStore.getOrCreate(userWalletId)
            .mapLeft(PolymarketSessionKeyLifecycleError::Failed)
            .bind()
        val previous = replacement.previous
        val previousValidUntil = previous.validUntil
        when {
            previousValidUntil == null || !clock.instant().isBefore(previousValidUntil) -> {
                enableWith(userWalletId, authorizeBatch(sessionKeyAddress), replacedAddress = previous.address)
            }
            replacement is PolymarketSessionKeyDeviceState.Replace.ByOverwrite -> {
                enableWith(
                    userWalletId = userWalletId,
                    authorize = authorizeBatch(sessionKeyAddress, replacesSessionKeyAddress = previous.address),
                )
            }
            else -> revokeThenAuthorize(
                userWalletId = userWalletId,
                revokedAddress = previous.address,
                authorize = authorizeBatch(sessionKeyAddress),
                purpose = PolymarketPendingAuthorization.Purpose.REPLACE,
            )
        }
    }

    fun revoke(userWalletId: UserWalletId, sessionKeyAddress: String): Flow<PolymarketSessionKeyProgress> =
        operation(userWalletId, canAskToLink = true) {
            val revoke = PolymarketSessionKeyBatch.Revoke(sessionKeyAddress = sessionKeyAddress)
            emit(PolymarketSessionKeyProgress.Signing)
            val held = depositWalletLock.withSessionKeyOperation(userWalletId) {
                val revocation = revocationOf(sign(userWalletId, nonEmptyListOf(revoke)))
                sendHolding(section = this, deadline = revocation.deadline) {
                    revocation to with(submitter) { sendRevocation(userWalletId, revocation) }
                }
            }.getOrElse { operationInProgress(it) }
            val (revocation, revoking) = held.sent
            releasingOnOutcome(held.hold) {
                with(submitter) { awaitRevoked(userWalletId, revocation.ownerAddress, revoking) }
            }
        }

    fun resume(userWalletId: UserWalletId): Flow<PolymarketSessionKeyProgress> =
        operation(userWalletId, isResume = true) {
            val held = depositWalletLock.withSessionKeyOperation(userWalletId) {
                holdingAccepted(section = this) { onAccepted -> with(renewal) { resume(userWalletId, onAccepted) } }
            }.getOrElse { operationInProgress(it) }
            awaitActiveHeld(userWalletId, held)
        }

    suspend fun setEnabled(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
        isEnabled: Boolean,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> {
        val toggled = toggle(userWalletId, sessionKeyAddress, isEnabled)
        if (toggled.leftOrNull() != PolymarketSessionKeyError.WalletNotAuthorized) return toggled
        if (!walletRelinker.relink(userWalletId)) return toggled

        return toggle(userWalletId, sessionKeyAddress, isEnabled).onLeft { error ->
            if (error == PolymarketSessionKeyError.WalletNotAuthorized) walletRelinker.stopAsking(userWalletId)
        }
    }

    private suspend fun toggle(
        userWalletId: UserWalletId,
        sessionKeyAddress: String,
        isEnabled: Boolean,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> {
        var result = sessionKeyRepository.setSessionKeyEnabled(userWalletId, sessionKeyAddress, isEnabled)
        repeat(BUSY_ATTEMPTS) {
            val error = result.leftOrNull()
            if (error != PolymarketSessionKeyError.SessionKeyBusy && error != PolymarketSessionKeyError.Network) {
                return result
            }
            delay(BUSY_RETRY_DELAY)
            result = sessionKeyRepository.setSessionKeyEnabled(userWalletId, sessionKeyAddress, isEnabled)
        }
        return result
    }

    private suspend fun SessionKeyOperationScope.enableWith(
        userWalletId: UserWalletId,
        authorize: PolymarketSessionKeyBatch.Authorize,
        replacedAddress: String? = null,
    ): PolymarketSessionKey {
        emit(PolymarketSessionKeyProgress.Signing)
        val held = depositWalletLock.withSessionKeyOperation(userWalletId) {
            val authorization = authorizationOf(sign(userWalletId, nonEmptyListOf(authorize), replacedAddress))
            sendHolding(section = this, deadline = authorization.deadline) {
                with(submitter) { sendAuthorization(userWalletId = userWalletId, authorization = authorization) }
            }
        }.getOrElse { operationInProgress(it) }
        return awaitActiveHeld(userWalletId, held)
    }

    private suspend fun SessionKeyOperationScope.revokeThenAuthorize(
        userWalletId: UserWalletId,
        revokedAddress: String,
        authorize: PolymarketSessionKeyBatch.Authorize,
        purpose: PolymarketPendingAuthorization.Purpose,
    ): PolymarketSessionKey {
        val batches = nonEmptyListOf(PolymarketSessionKeyBatch.Revoke(sessionKeyAddress = revokedAddress), authorize)
        emit(PolymarketSessionKeyProgress.Signing)
        val held = depositWalletLock.withSessionKeyOperation(userWalletId) {
            val signed = sign(userWalletId, batches)
            val interrupted = PolymarketPendingAuthorization(
                revocation = revocationOf(signed),
                authorization = authorizationOf(signed),
                purpose = purpose,
            )
            holdingAccepted(section = this) { onAccepted ->
                with(renewal) { revokeThenAuthorize(userWalletId, interrupted, onAccepted) }
            }
        }.getOrElse { operationInProgress(it) }
        return awaitActiveHeld(userWalletId, held)
    }

    private suspend fun SessionKeyOperationScope.awaitActiveHeld(
        userWalletId: UserWalletId,
        held: Held<Pair<PolymarketSessionKeyAuthorization, PolymarketSessionKey>>,
    ): PolymarketSessionKey {
        val (sent, pending) = held.sent
        emit(PolymarketSessionKeyProgress.Authorizing(pending))
        return releasingOnOutcome(held.hold) {
            with(submitter) { awaitActive(userWalletId, sent.ownerAddress, pending) }
        }
    }

    private suspend fun SessionKeyOperationScope.ensureStillSendable(
        userWalletId: UserWalletId,
        authorization: PolymarketSessionKeyAuthorization,
    ) {
        ensure(!submitter.isExpired(authorization)) {
            TangemLogger.i("Polymarket session key authorization signed earlier expired before it was sent")
            PolymarketSessionKeyLifecycleError.StaleSignature(cause = null)
        }
        val walletNonce = polymarketRepository.getRelayerNonce(ownerAddress = authorization.ownerAddress)
            .onLeft { TangemLogger.e("Polymarket wallet nonce not read to send a signed authorization: $it") }
            .mapLeft { PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network) }
            .bind()
        ensure(walletNonce.toString() == authorization.nonce) {
            val signedFor = authorization.nonce
            TangemLogger.e("Polymarket session key authorization signed for $signedFor, the wallet is on $walletNonce")
            PolymarketSessionKeyLifecycleError.StaleSignature(cause = null)
        }
        ensure(sessionKeyStore.heldAddress(userWalletId).equals(authorization.sessionKeyAddress, ignoreCase = true)) {
            TangemLogger.e("Polymarket session key authorization signed earlier: its key is no longer held here")
            PolymarketSessionKeyLifecycleError.KeyMissing
        }
    }

    private suspend fun SessionKeyOperationScope.sign(
        userWalletId: UserWalletId,
        batches: NonEmptyList<PolymarketSessionKeyBatch>,
        replacedAddress: String? = null,
    ): PolymarketSignedSessionKeyBatches {
        ensureNoOtherChangeSettles(userWalletId, batches, replacedAddress)
        val signed = signBatches(userWalletId, batches).mapLeft(PolymarketSessionKeyLifecycleError::Failed).bind()
        signed.ownerClobAuth?.let { clobAuth ->
            deriveApiCredentials(
                userWalletId = userWalletId,
                ownerAddress = signed.ownerAddress(),
                l1Signature = clobAuth.l1Signature,
                timestamp = clobAuth.timestamp,
            ).onLeft { error -> TangemLogger.e("Polymarket owner credentials not derived with a session key: $error") }
        }
        return signed
    }

    private suspend fun SessionKeyOperationScope.ensureNoOtherChangeSettles(
        userWalletId: UserWalletId,
        batches: NonEmptyList<PolymarketSessionKeyBatch>,
        replacedAddress: String?,
    ) {
        val targetAddresses = batches.toList().flatMap { batch ->
            listOfNotNull(
                batch.sessionKeyAddress,
                (batch as? PolymarketSessionKeyBatch.Authorize)?.replacesSessionKeyAddress,
            )
        } + listOfNotNull(replacedAddress)
        val isAnotherChangeSettling = relay.isAnotherChangeSettling(userWalletId, besides = targetAddresses)
            .onLeft { TangemLogger.e("Polymarket session keys not read before signing a session key change: $it") }
            .mapLeft { PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network) }
            .bind()
        ensure(!isAnotherChangeSettling) {
            TangemLogger.i("Polymarket session key change not signed: another key of the wallet is still settling")
            PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.WalletBusy(retryAfter = null))
        }
    }

    private suspend fun authorizeBatch(sessionKeyAddress: String, replacesSessionKeyAddress: String? = null) =
        PolymarketSessionKeyBatch.Authorize(
            sessionKeyAddress = sessionKeyAddress,
            deviceId = deviceIdProvider.deviceId(),
            deviceName = deviceIdProvider.deviceName,
            replacesSessionKeyAddress = replacesSessionKeyAddress,
        )

    private fun operation(
        userWalletId: UserWalletId,
        isResume: Boolean = false,
        canAskToLink: Boolean = false,
        block: suspend SessionKeyOperationScope.() -> PolymarketSessionKey,
    ): Flow<PolymarketSessionKeyProgress> = flow {
        val walletLink = if (canAskToLink) SessionKeyWalletLink(walletRelinker, userWalletId) else null
        val result = exclusively(userWalletId) {
            either {
                if (!isResume) with(renewal) { ensureNothingPending(userWalletId) }
                SessionKeyOperationScope(raise = this, collector = this@flow, walletLink = walletLink).block()
            }
        }
        emit(PolymarketSessionKeyProgress.Finished(result))
    }

    private suspend fun <T> exclusively(
        userWalletId: UserWalletId,
        action: suspend () -> Either<PolymarketSessionKeyLifecycleError, T>,
    ): Either<PolymarketSessionKeyLifecycleError, T> {
        if (!walletsInOperation.add(userWalletId)) {
            TangemLogger.i("Polymarket session key operation refused: another one is in progress for the wallet")
            return PolymarketSessionKeyLifecycleError.OperationInProgress.left()
        }
        return try {
            action()
        } finally {
            walletsInOperation.remove(userWalletId)
        }
    }

    private fun Raise<PolymarketSessionKeyLifecycleError>.operationInProgress(
        by: PolymarketDepositWalletLock.Busy,
    ): Nothing {
        TangemLogger.i("Polymarket session key operation refused: the deposit wallet is held by $by")
        raise(PolymarketSessionKeyLifecycleError.OperationInProgress)
    }

    private fun Raise<PolymarketSessionKeyLifecycleError>.unexpectedBatches(): Nothing =
        raise(PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.MalformedRequest))

    private fun SessionKeyOperationScope.authorizationOf(signed: PolymarketSignedSessionKeyBatches) = signed.batches
        .filterIsInstance<PolymarketSignedSessionKeyBatches.Signed.Authorization>()
        .singleOrNull()
        ?.authorization
        ?: unexpectedBatches()

    private fun SessionKeyOperationScope.revocationOf(signed: PolymarketSignedSessionKeyBatches) =
        (signed.batches.first() as? PolymarketSignedSessionKeyBatches.Signed.Revocation)?.revocation
            ?: unexpectedBatches()

    private companion object {
        const val BUSY_ATTEMPTS = 4
        val BUSY_RETRY_DELAY = 1_500.milliseconds
    }
}

private fun PolymarketSignedSessionKeyBatches.ownerAddress(): String = when (val batch = batches.first()) {
    is PolymarketSignedSessionKeyBatches.Signed.Authorization -> batch.authorization.ownerAddress
    is PolymarketSignedSessionKeyBatches.Signed.Revocation -> batch.revocation.ownerAddress
}

private typealias AcceptedAuthorization = Pair<PolymarketSessionKeyAuthorization, PolymarketSessionKey>

private class Held<T>(val sent: T, val hold: PolymarketDepositWalletLock.Hold)

private suspend fun <T> SessionKeyOperationScope.sendHolding(
    section: PolymarketDepositWalletLock.Section,
    deadline: String,
    send: suspend SessionKeyOperationScope.() -> T,
): Held<T> {
    val hold = section.hold(by = PolymarketDepositWalletLock.Busy.FAST_TRADING_CHANGE, deadline = deadline)
    val sent = attempt(send)
        .onLeft { error -> if (!error.mayStillExecute()) hold.release() }
        .bind()
    return Held(sent = sent, hold = hold)
}

private suspend fun holdingAccepted(
    section: PolymarketDepositWalletLock.Section,
    accept: suspend (onAccepted: (AcceptedAuthorization) -> Unit) -> AcceptedAuthorization,
): Held<AcceptedAuthorization> {
    var hold: PolymarketDepositWalletLock.Hold? = null
    val sent = accept { accepted ->
        val deadline = accepted.first.deadline
        hold = section.hold(by = PolymarketDepositWalletLock.Busy.FAST_TRADING_CHANGE, deadline = deadline)
    }
    return Held(sent = sent, hold = checkNotNull(hold))
}

private suspend fun <T> SessionKeyOperationScope.releasingOnOutcome(
    hold: PolymarketDepositWalletLock.Hold,
    await: suspend SessionKeyOperationScope.() -> T,
): T {
    val outcome = attempt(await)
    if (outcome.settlesHold()) hold.release()
    return outcome.bind()
}

private suspend fun <T> SessionKeyOperationScope.attempt(
    block: suspend SessionKeyOperationScope.() -> T,
): Either<PolymarketSessionKeyLifecycleError, T> = either {
    SessionKeyOperationScope(raise = this, collector = this@attempt, walletLink = walletLink).block()
}

internal fun PolymarketSessionKeyLifecycleError.mayStillExecute(): Boolean = when (this) {
    is PolymarketSessionKeyLifecycleError.Failed -> cause.mayBeEchoOfSent()
    is PolymarketSessionKeyLifecycleError.StaleSignature -> cause == null ||
        cause == PolymarketSessionKeyError.NonceAlreadyUsed ||
        cause is PolymarketSessionKeyError.RelayerRejected
    PolymarketSessionKeyLifecycleError.KeyMissing,
    PolymarketSessionKeyLifecycleError.OperationInProgress,
    is PolymarketSessionKeyLifecycleError.AuthorizationFailed,
    is PolymarketSessionKeyLifecycleError.RevocationFailed,
    is PolymarketSessionKeyLifecycleError.Unsettled,
    is PolymarketSessionKeyLifecycleError.CredentialsUnavailable,
    is PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable,
    -> false
}

private fun PolymarketSessionKeyError.mayBeEchoOfSent(): Boolean = when (this) {
    PolymarketSessionKeyError.Network,
    PolymarketSessionKeyError.UpstreamUnavailable,
    is PolymarketSessionKeyError.WalletBusy,
    PolymarketSessionKeyError.SessionKeyBusy,
    is PolymarketSessionKeyError.Unknown,
    is PolymarketSessionKeyError.Failure,
    PolymarketSessionKeyError.NonceAlreadyUsed,
    is PolymarketSessionKeyError.RelayerRejected,
    PolymarketSessionKeyError.Unauthorized,
    PolymarketSessionKeyError.WalletNotAuthorized,
    PolymarketSessionKeyError.WalletNotReady,
    -> true
    PolymarketSessionKeyError.KeyMissing,
    PolymarketSessionKeyError.InvalidDigest,
    is PolymarketSessionKeyError.InvalidAddress,
    is PolymarketSessionKeyError.PreparationFailed,
    is PolymarketSessionKeyError.SigningFailed,
    PolymarketSessionKeyError.InvalidWalletId,
    PolymarketSessionKeyError.MalformedRequest,
    PolymarketSessionKeyError.InvalidDeadline,
    PolymarketSessionKeyError.InvalidValidUntil,
    PolymarketSessionKeyError.InvalidCall,
    PolymarketSessionKeyError.InvalidSignature,
    PolymarketSessionKeyError.WalletNotOwned,
    PolymarketSessionKeyError.SessionKeyNotFound,
    PolymarketSessionKeyError.SessionKeyOwnedByAnotherWallet,
    PolymarketSessionKeyError.DeviceHasSessionKey,
    PolymarketSessionKeyError.InvalidReplacement,
    PolymarketSessionKeyError.SessionKeyLimitReached,
    PolymarketSessionKeyError.SessionKeyNotToggleable,
    -> false
}

internal fun Either<PolymarketSessionKeyLifecycleError, *>.settlesHold(): Boolean = when (leftOrNull()) {
    null,
    is PolymarketSessionKeyLifecycleError.AuthorizationFailed,
    is PolymarketSessionKeyLifecycleError.RevocationFailed,
    is PolymarketSessionKeyLifecycleError.CredentialsUnavailable,
    is PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable,
    -> true
    is PolymarketSessionKeyLifecycleError.Unsettled,
    is PolymarketSessionKeyLifecycleError.Failed,
    is PolymarketSessionKeyLifecycleError.StaleSignature,
    PolymarketSessionKeyLifecycleError.KeyMissing,
    PolymarketSessionKeyLifecycleError.OperationInProgress,
    -> false
}