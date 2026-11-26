package com.tangem.domain.polymarket.interactor

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.ensure
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketClobIdentity
import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyLifecycleError
import com.tangem.domain.polymarket.model.PolymarketSessionKeyProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyRevocation
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionCredentialsProvider
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyRelay
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.sessionkey.isSettling
import com.tangem.domain.polymarket.signing.PolymarketRelayerDeadline
import com.tangem.domain.polymarket.usecase.GetPolymarketApiCredentialsUseCase
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import java.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class PolymarketSessionKeySubmitter(
    private val relay: PolymarketSessionKeyRelay,
    private val sessionCredentialsProvider: PolymarketSessionCredentialsProvider,
    private val tradingStore: PolymarketSessionKeyTradingStore,
    private val getApiCredentials: GetPolymarketApiCredentialsUseCase,
    private val clock: Clock,
) {

    /** @param relayerRejectionRetries resends of an authorization the relayer rejected while an action is in flight */
    suspend fun SessionKeyOperationScope.sendAuthorization(
        userWalletId: UserWalletId,
        authorization: PolymarketSessionKeyAuthorization,
        relayerRejectionRetries: Int = 0,
    ): Pair<PolymarketSessionKeyAuthorization, PolymarketSessionKey> {
        var retriesLeft = relayerRejectionRetries
        while (true) {
            ensure(!isExpired(authorization)) {
                TangemLogger.i("Polymarket session key authorization expired before it was sent")
                PolymarketSessionKeyLifecycleError.StaleSignature(cause = null)
            }
            val result = requestOnceLinked(isSendable = { !isExpired(authorization) }) {
                relay.authorize(userWalletId, authorization)
            }
            val busyResendDelay = busyResendDelay(result, authorization.deadline)
            val rejection = result.leftOrNull() as? PolymarketSessionKeyError.RelayerRejected
            when {
                busyResendDelay != null -> {
                    TangemLogger.i("Polymarket wallet busy, sending the same authorization in $busyResendDelay")
                    delay(busyResendDelay)
                }
                rejection != null && retriesLeft > 0 -> {
                    retriesLeft--
                    TangemLogger.i(
                        "Polymarket session key authorization rejected by the relayer, sending it again: $rejection",
                    )
                    delay(RELAYER_REJECTION_RETRY_DELAY)
                }
                else -> return authorization to sent(result)
            }
        }
    }

    suspend fun SessionKeyOperationScope.sendRevocation(
        userWalletId: UserWalletId,
        revocation: PolymarketSessionKeyRevocation,
    ): PolymarketSessionKey = sent(
        requestOnceLinked(isSendable = { !isExpired(revocation) }) {
            revokeResendingWhileBusy(userWalletId, revocation)
        },
    )

    private suspend fun revokeResendingWhileBusy(
        userWalletId: UserWalletId,
        revocation: PolymarketSessionKeyRevocation,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> {
        val result = relay.revoke(userWalletId, revocation)
        val busyResendDelay = busyResendDelay(result, revocation.deadline) ?: return result
        if (isAnotherChangeSettling(userWalletId, revocation)) {
            TangemLogger.i("Polymarket wallet busy with another session key change, the revocation is not sent again")
            return result
        }
        TangemLogger.i("Polymarket wallet busy, sending the same revocation in $busyResendDelay")
        delay(busyResendDelay)
        return relay.revoke(userWalletId, revocation)
    }

    private suspend fun isAnotherChangeSettling(
        userWalletId: UserWalletId,
        revocation: PolymarketSessionKeyRevocation,
    ): Boolean = relay.isAnotherChangeSettling(userWalletId, besides = listOf(revocation.sessionKeyAddress))
        .onLeft { TangemLogger.e("Polymarket session keys not read before resending a busy revocation: $it") }
        .getOrElse { false }

    private fun SessionKeyOperationScope.sent(
        result: Either<PolymarketSessionKeyError, PolymarketSessionKey>,
    ): PolymarketSessionKey = result
        .mapLeft { error ->
            if (error.needsNewSignature()) {
                TangemLogger.i("Polymarket session key batch refused for its signature: $error")
                PolymarketSessionKeyLifecycleError.StaleSignature(cause = error)
            } else {
                PolymarketSessionKeyLifecycleError.Failed(error)
            }
        }
        .bind()

    private suspend fun SessionKeyOperationScope.requestOnceLinked(
        isSendable: () -> Boolean = { true },
        request: suspend () -> Either<PolymarketSessionKeyError, PolymarketSessionKey>,
    ): Either<PolymarketSessionKeyError, PolymarketSessionKey> {
        val result = request()
        val link = walletLink ?: return result
        if (result.leftOrNull() != PolymarketSessionKeyError.WalletNotAuthorized || !isSendable()) return result
        if (!link.relinkOnce() || !isSendable()) return result

        TangemLogger.i("Polymarket session key request sent again as signed after linking the wallet")
        return request().onLeft { error ->
            if (error == PolymarketSessionKeyError.WalletNotAuthorized) link.stopAsking()
        }
    }

    suspend fun SessionKeyOperationScope.awaitRevoked(
        userWalletId: UserWalletId,
        ownerAddress: String,
        revoking: PolymarketSessionKey,
    ): PolymarketSessionKey {
        emit(PolymarketSessionKeyProgress.Revoking(revoking))
        val settled = when (val settlement = relay.settle(userWalletId, revoking)) {
            is PolymarketSessionKeyRelay.Settlement.Settled -> settlement.sessionKey
            is PolymarketSessionKeyRelay.Settlement.Dropped -> {
                confirmUnlisted(userWalletId, ownerAddress, dropped = settlement.sessionKey)
            }
        }
        ensure(!settled.status.isSettling()) { PolymarketSessionKeyLifecycleError.Unsettled(settled) }
        ensure(settled.status == PolymarketSessionKeyStatus.REVOKED) {
            TangemLogger.e("Polymarket session key ${settled.address} not revoked, back to ${settled.status}")
            PolymarketSessionKeyLifecycleError.RevocationFailed(settled)
        }
        return settled
    }

    suspend fun SessionKeyOperationScope.awaitActive(
        userWalletId: UserWalletId,
        ownerAddress: String,
        pending: PolymarketSessionKey,
    ): PolymarketSessionKey {
        val settled = when (val settlement = relay.settle(userWalletId, pending)) {
            is PolymarketSessionKeyRelay.Settlement.Settled -> settlement.sessionKey
            is PolymarketSessionKeyRelay.Settlement.Dropped -> {
                TangemLogger.e("Polymarket session key ${settlement.sessionKey.address} dropped while authorizing")
                raise(PolymarketSessionKeyLifecycleError.AuthorizationFailed(settlement.sessionKey))
            }
        }
        ensure(!settled.status.isSettling()) { PolymarketSessionKeyLifecycleError.Unsettled(settled) }
        ensure(settled.status == PolymarketSessionKeyStatus.ACTIVE) {
            TangemLogger.e("Polymarket session key ${settled.address} not authorized: ${settled.status}")
            PolymarketSessionKeyLifecycleError.AuthorizationFailed(settled)
        }
        tradingStore.markAuthorized(userWalletId, settled.address)
        awaitReady(userWalletId = userWalletId, ownerAddress = ownerAddress, active = settled)
        return settled
    }

    fun isExpired(authorization: PolymarketSessionKeyAuthorization): Boolean = !timeLeft(authorization).isPositive()

    private fun isExpired(revocation: PolymarketSessionKeyRevocation): Boolean = !PolymarketRelayerDeadline.timeLeft(
        deadline = revocation.deadline,
        nowMillis = nowWithMarginMillis(),
    ).isPositive()

    fun timeLeft(authorization: PolymarketSessionKeyAuthorization): Duration = PolymarketRelayerDeadline.timeLeft(
        deadline = authorization.deadline,
        nowMillis = nowWithMarginMillis(),
    )

    fun nowWithMarginMillis(): Long = clock.millis() + PolymarketRelayerDeadline.SEND_MARGIN_MILLIS

    private fun busyResendDelay(result: Either<PolymarketSessionKeyError, *>, deadline: String): Duration? {
        val busy = result.leftOrNull() as? PolymarketSessionKeyError.WalletBusy ?: return null
        val retryAfter = busy.retryAfter ?: DEFAULT_BUSY_RETRY_AFTER
        val timeLeft = PolymarketRelayerDeadline.timeLeft(deadline = deadline, nowMillis = nowWithMarginMillis())
        if (retryAfter >= timeLeft) {
            TangemLogger.i("Polymarket wallet busy past the signature deadline, not sending the request again")
            return null
        }
        return retryAfter
    }

    suspend fun SessionKeyOperationScope.ensureUnlisted(
        userWalletId: UserWalletId,
        revocation: PolymarketSessionKeyRevocation,
    ): PolymarketSessionKey {
        val dropped = droppedRecordOf(revocation)
        emit(PolymarketSessionKeyProgress.Revoking(dropped))
        val credentials = getApiCredentials(userWalletId) ?: run {
            TangemLogger.e("Polymarket session key ${dropped.address} record dropped, no owner to check it is unlisted")
            raise(PolymarketSessionKeyLifecycleError.Unsettled(dropped))
        }
        val owner = PolymarketClobIdentity.Owner(address = revocation.ownerAddress, credentials = credentials)
        when (val unlisting = relay.awaitUnlisted(owner, dropped.address)) {
            PolymarketSessionKeyRelay.Unlisting.Gone -> {
                TangemLogger.i("Polymarket session key ${dropped.address} record dropped and unlisted, revoked")
            }
            PolymarketSessionKeyRelay.Unlisting.StillListed -> {
                TangemLogger.i("Polymarket session key ${dropped.address} record dropped but still listed")
                raise(PolymarketSessionKeyLifecycleError.Unsettled(dropped))
            }
            is PolymarketSessionKeyRelay.Unlisting.Unread -> {
                TangemLogger.e("Polymarket session signers not read for a dropped key record: ${unlisting.error}")
                raise(PolymarketSessionKeyLifecycleError.Failed(PolymarketSessionKeyError.Network))
            }
        }
        return dropped.copy(status = PolymarketSessionKeyStatus.REVOKED)
    }

    private suspend fun SessionKeyOperationScope.confirmUnlisted(
        userWalletId: UserWalletId,
        ownerAddress: String,
        dropped: PolymarketSessionKey,
    ): PolymarketSessionKey {
        val credentials = getApiCredentials(userWalletId) ?: run {
            TangemLogger.e("Polymarket session key ${dropped.address} dropped while revoking, no owner to check it")
            raise(PolymarketSessionKeyLifecycleError.Unsettled(dropped))
        }
        val owner = PolymarketClobIdentity.Owner(address = ownerAddress, credentials = credentials)
        val unlisting = relay.awaitUnlisted(owner, dropped.address)
        ensure(unlisting == PolymarketSessionKeyRelay.Unlisting.Gone) {
            TangemLogger.e("Polymarket session key ${dropped.address} dropped while revoking, unconfirmed: $unlisting")
            PolymarketSessionKeyLifecycleError.Unsettled(dropped)
        }
        TangemLogger.i("Polymarket session key ${dropped.address} dropped while revoking and unlisted, revoked")
        return dropped.copy(status = PolymarketSessionKeyStatus.REVOKED)
    }

    private suspend fun SessionKeyOperationScope.awaitReady(
        userWalletId: UserWalletId,
        ownerAddress: String,
        active: PolymarketSessionKey,
    ) {
        emit(PolymarketSessionKeyProgress.CheckingReadiness(active))
        sessionCredentialsProvider.get(userWalletId)
            .mapLeft { PolymarketSessionKeyLifecycleError.CredentialsUnavailable(sessionKey = active, cause = it) }
            .bind()
        val credentials = getApiCredentials(userWalletId)
            ?: raise(PolymarketSessionKeyLifecycleError.OwnerCredentialsUnavailable(active))
        val validUntil = active.validUntil
        val isListed = validUntil != null && relay.awaitListing(
            owner = PolymarketClobIdentity.Owner(address = ownerAddress, credentials = credentials),
            sessionKey = active,
        )
        if (validUntil == null || !isListed) {
            TangemLogger.i("Polymarket does not list the active session key ${active.address} yet, left to reconcile")
            return
        }
        tradingStore.markReadyOnExchange(userWalletId, active.address, validUntil)
    }

    private fun droppedRecordOf(revocation: PolymarketSessionKeyRevocation) = PolymarketSessionKey(
        address = revocation.sessionKeyAddress.lowercase(),
        deviceId = null,
        deviceName = null,
        isEnabled = false,
        status = PolymarketSessionKeyStatus.REVOKING,
        scopes = emptyList(),
        validUntil = null,
        renewAfter = null,
        authorizedAt = null,
        createdAt = clock.instant(),
    )

    private companion object {
        val RELAYER_REJECTION_RETRY_DELAY = 3.seconds
        val DEFAULT_BUSY_RETRY_AFTER = 5.seconds
    }
}

private fun PolymarketSessionKeyError.needsNewSignature(): Boolean =
    this is PolymarketSessionKeyError.RelayerRejected ||
        this == PolymarketSessionKeyError.NonceAlreadyUsed ||
        this == PolymarketSessionKeyError.InvalidDeadline ||
        this == PolymarketSessionKeyError.InvalidValidUntil