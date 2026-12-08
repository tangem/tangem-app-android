package com.tangem.domain.polymarket.sessionkey

import com.tangem.domain.polymarket.model.PolymarketSessionKey
import com.tangem.domain.polymarket.model.PolymarketSessionKeyStatus
import com.tangem.domain.polymarket.model.PolymarketSessionSigner
import com.tangem.domain.polymarket.model.newestFor
import com.tangem.domain.polymarket.model.newestPerAddress
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyDeviceState.Replace
import java.time.Duration
import java.time.Instant

object PolymarketSessionKeyAssessor {

    internal val SIGNING_EXPIRY_MARGIN: Duration = Duration.ofMinutes(10)
    private val READINESS_GRACE: Duration = Duration.ofMinutes(10)
    private val RENEWAL_FALLBACK_WINDOW: Duration = Duration.ofDays(30)

    fun isRenewDue(sessionKey: PolymarketSessionKey, now: Instant): Boolean {
        if (sessionKey.isExpiredAt(now)) return false
        val dueFrom = renewDueFrom(sessionKey) ?: return false
        return now >= dueFrom
    }

    fun renewDueFrom(sessionKey: PolymarketSessionKey): Instant? =
        sessionKey.renewAfter ?: sessionKey.validUntil?.minus(RENEWAL_FALLBACK_WINDOW)

    fun isOutOfSync(sessionKey: PolymarketSessionKey, missingOnExchange: Set<String>): Boolean =
        sessionKey.address in missingOnExchange || !sessionKey.scopes.areTradingScopes()

    fun assess(snapshot: PolymarketSessionKeySnapshot): PolymarketSessionKeyAssessment {
        val reconciliation = reconcile(snapshot)
        return PolymarketSessionKeyAssessment(
            deviceState = resolveDeviceState(snapshot, reconciliation),
            reconciliation = reconciliation,
            nextChangeAt = nextChangeAt(snapshot),
        )
    }

    private fun nextChangeAt(snapshot: PolymarketSessionKeySnapshot): Instant? {
        val activeKeys = snapshot.sessionKeys
            .newestPerAddress()
            .filter { it.status == PolymarketSessionKeyStatus.ACTIVE }
        val own = snapshot.ownRecord()?.takeIf { it.status == PolymarketSessionKeyStatus.ACTIVE }
        val ownBoundaries = listOfNotNull(
            own?.validUntil?.minus(SIGNING_EXPIRY_MARGIN),
            own?.let(::renewDueFrom),
        )
        val expiries = activeKeys.mapNotNull { it.validUntil }
        val readinessGraces = if (snapshot.signers == null) {
            emptyList()
        } else {
            activeKeys.mapNotNull { it.authorizedAt?.plus(READINESS_GRACE) }
        }
        return (ownBoundaries + expiries + readinessGraces).filter { it > snapshot.now }.minOrNull()
    }

    private fun resolveDeviceState(
        snapshot: PolymarketSessionKeySnapshot,
        reconciliation: PolymarketSessionKeyReconciliation,
    ): PolymarketSessionKeyDeviceState {
        val missingOnExchange = (reconciliation as? PolymarketSessionKeyReconciliation.Checked)
            ?.missingOnExchange
            .orEmpty()
        val own = snapshot.ownRecord()

        own?.let { resolveLiveOwnState(it, snapshot.now, missingOnExchange) }?.let { return it }

        val previous = snapshot.sessionKeys.newestPerAddress().firstOrNull { it.isLivePreviousOf(snapshot) }
        if (previous != null) {
            return when {
                previous.status != PolymarketSessionKeyStatus.ACTIVE -> {
                    PolymarketSessionKeyDeviceState.WaitingForPrevious(previous)
                }
                previous.address in missingOnExchange -> Replace.ByOverwrite(previous)
                else -> Replace.ByRevocation(previous)
            }
        }

        return when {
            own == null -> PolymarketSessionKeyDeviceState.OfferEnable
            own.status == PolymarketSessionKeyStatus.FAILED && snapshot.signers.orEmpty().any {
                it.address.equals(own.address, ignoreCase = true)
            } -> PolymarketSessionKeyDeviceState.RepairByRenewal(own)
            else -> PolymarketSessionKeyDeviceState.Reenable(own)
        }
    }

    private fun PolymarketSessionKeySnapshot.ownRecord(): PolymarketSessionKey? =
        localKeyAddress?.let(sessionKeys::newestFor)

    private fun resolveLiveOwnState(
        own: PolymarketSessionKey,
        now: Instant,
        missingOnExchange: Set<String>,
    ): PolymarketSessionKeyDeviceState? = when (own.status) {
        PolymarketSessionKeyStatus.PENDING -> PolymarketSessionKeyDeviceState.Enabling(own)
        PolymarketSessionKeyStatus.REVOKING -> PolymarketSessionKeyDeviceState.Revoking(own)
        PolymarketSessionKeyStatus.ACTIVE -> when {
            own.isExpiredAt(now) || own.address in missingOnExchange -> {
                PolymarketSessionKeyDeviceState.Reenable(own)
            }
            !own.isEnabled -> PolymarketSessionKeyDeviceState.Disabled(own, isRenewDue = isRenewDue(own, now))
            own.isExpiredAt(now + SIGNING_EXPIRY_MARGIN) -> PolymarketSessionKeyDeviceState.RenewalRequired(own)
            else -> PolymarketSessionKeyDeviceState.Active(own, isRenewDue = isRenewDue(own, now))
        }
        PolymarketSessionKeyStatus.REVOKED,
        PolymarketSessionKeyStatus.EXPIRED,
        PolymarketSessionKeyStatus.FAILED,
        PolymarketSessionKeyStatus.UNKNOWN,
        -> null
    }

    private fun PolymarketSessionKey.isLivePreviousOf(snapshot: PolymarketSessionKeySnapshot): Boolean {
        if (deviceId != snapshot.deviceId || address.equals(snapshot.localKeyAddress, ignoreCase = true)) return false
        return when (status) {
            PolymarketSessionKeyStatus.PENDING,
            PolymarketSessionKeyStatus.REVOKING,
            -> true
            PolymarketSessionKeyStatus.ACTIVE -> !isExpiredAt(snapshot.now)
            PolymarketSessionKeyStatus.REVOKED,
            PolymarketSessionKeyStatus.EXPIRED,
            PolymarketSessionKeyStatus.FAILED,
            PolymarketSessionKeyStatus.UNKNOWN,
            -> false
        }
    }

    private fun reconcile(snapshot: PolymarketSessionKeySnapshot): PolymarketSessionKeyReconciliation {
        val signers = snapshot.signers ?: return PolymarketSessionKeyReconciliation.Unavailable
        val listed = signers.mapTo(mutableSetOf()) { it.address.lowercase() }
        val newestRecords = snapshot.sessionKeys.newestPerAddress().associateBy { it.address.lowercase() }
        val missingOnExchange = newestRecords
            .filterKeys { it !in listed }
            .values
            .filter { it.isSettledActiveAt(snapshot.now) }
            .mapTo(mutableSetOf()) { it.address }
            .plus(listOfNotNull(snapshot.ownRecordListedWithOtherTerms(signers)?.address))
        return PolymarketSessionKeyReconciliation.Checked(
            foreignSigners = signers.filter { signer ->
                isForeign(signer, newestRecords[signer.address.lowercase()], snapshot)
            },
            missingOnExchange = missingOnExchange,
            listedSigners = listed,
        )
    }

    private fun isForeign(
        signer: PolymarketSessionSigner,
        record: PolymarketSessionKey?,
        snapshot: PolymarketSessionKeySnapshot,
    ): Boolean {
        if (record == null) return true
        return when (record.status) {
            PolymarketSessionKeyStatus.PENDING,
            PolymarketSessionKeyStatus.REVOKING,
            -> false
            PolymarketSessionKeyStatus.ACTIVE ->
                record.isPastReadinessGraceAt(snapshot.now) && !signer.carriesTermsOf(record)
            PolymarketSessionKeyStatus.FAILED -> !record.address.equals(snapshot.localKeyAddress, ignoreCase = true)
            PolymarketSessionKeyStatus.REVOKED,
            PolymarketSessionKeyStatus.EXPIRED,
            PolymarketSessionKeyStatus.UNKNOWN,
            -> true
        }
    }

    private fun PolymarketSessionKeySnapshot.ownRecordListedWithOtherTerms(
        signers: List<PolymarketSessionSigner>,
    ): PolymarketSessionKey? {
        val own = ownRecord()?.takeIf { it.isSettledActiveAt(now) } ?: return null
        val listings = signers.filter { signer -> signer.address.equals(own.address, ignoreCase = true) }
        return own.takeIf { listings.isNotEmpty() && listings.none { listing -> listing.carriesTermsOf(own) } }
    }

    private fun PolymarketSessionKey.isSettledActiveAt(now: Instant): Boolean =
        status == PolymarketSessionKeyStatus.ACTIVE && !isExpiredAt(now) && isPastReadinessGraceAt(now)

    private fun PolymarketSessionKey.isPastReadinessGraceAt(now: Instant): Boolean {
        val authorizedAt = authorizedAt ?: return false
        return Duration.between(authorizedAt, now) >= READINESS_GRACE
    }

    private fun PolymarketSessionKey.isExpiredAt(moment: Instant): Boolean {
        val validUntil = validUntil ?: return true
        return moment >= validUntil
    }
}