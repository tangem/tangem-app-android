package com.tangem.domain.polymarket.sessionkey

import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketOnboardingFastTrading
import com.tangem.domain.polymarket.model.PolymarketOnboardingProgress
import com.tangem.domain.polymarket.model.PolymarketSessionKeyAuthorization
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.signing.PolymarketApprovalsPayload
import com.tangem.domain.polymarket.signing.PolymarketRelayerDeadline
import com.tangem.domain.polymarket.usecase.GetPolymarketRelayerNonceUseCase
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigInteger

/**
 * The session key authorization an onboarding run signs in its own session, so fast trading costs no second tap.
 * A failure here only leaves fast trading off: it never reaches the run.
 */
class PolymarketOnboardingAuthorizationSigning(
    private val sessionKeyStore: PolymarketSessionKeyStore,
    private val deviceIdProvider: PolymarketDeviceIdProvider,
    private val getRelayerNonce: GetPolymarketRelayerNonceUseCase,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    /** @return `null` when this device has no key to offer, or does not answer in time to keep the run waiting */
    suspend fun device(userWalletId: UserWalletId): Device? {
        val device = withTimeoutOrNull(DEVICE_TIMEOUT_MILLIS) { readDevice(userWalletId) }
        if (device == null) TangemLogger.e("Onboarding fast trading: no session key for this run")
        return device
    }

    private suspend fun readDevice(userWalletId: UserWalletId): Device? {
        val sessionKeyAddress = sessionKeyStore.getOrCreate(userWalletId).getOrElse { error ->
            TangemLogger.e("Onboarding fast trading: the session key is unavailable: $error")
            return null
        }
        return runSuspendCatching {
            Device(
                sessionKeyAddress = sessionKeyAddress,
                id = deviceIdProvider.deviceId(),
                name = deviceIdProvider.deviceName,
            )
        }
            .onFailure { TangemLogger.e("Onboarding fast trading: the device id is unavailable", it) }
            .getOrNull()
    }

    /**
     * The nonce of an authorization that follows no approvals. Approvals already in flight hold the nonce, so that
     * run authorizes nothing; an unanswered read leaves fast trading off instead of holding the session.
     */
    private suspend fun walletNonce(addresses: PolymarketAddresses, entry: PolymarketWalletStatus): BigInteger? {
        if (entry != PolymarketWalletStatus.READY_TO_TRADE) {
            TangemLogger.i("Onboarding fast trading: no authorization while the wallet is $entry")
            return null
        }
        val nonce = withTimeoutOrNull(WALLET_NONCE_TIMEOUT_MILLIS) { getRelayerNonce(addresses).getOrNull() }
            ?.takeIf { it.signum() >= 0 }
        if (nonce == null) TangemLogger.e("Onboarding fast trading: the wallet nonce is unavailable")
        return nonce
    }

    /**
     * Fills in what the run hands over when it reports `Ready`: only at that moment is it known whether the
     * authorization is in time and on the wallet's next nonce.
     */
    fun handingOver(
        downstream: FlowCollector<PolymarketOnboardingProgress>,
        isRequested: Boolean,
        signed: SignedAuthorization?,
    ) = FlowCollector<PolymarketOnboardingProgress> { progress ->
        val ready = progress as? PolymarketOnboardingProgress.Ready
        downstream.emit(ready?.copy(fastTrading = result(isRequested, signed)) ?: progress)
    }

    private suspend fun result(isRequested: Boolean, signed: SignedAuthorization?) = when {
        !isRequested -> PolymarketOnboardingFastTrading.NotRequested
        signed == null -> PolymarketOnboardingFastTrading.NotEnabled
        !isOnNextNonce(signed) -> PolymarketOnboardingFastTrading.NotEnabled
        PolymarketRelayerDeadline.isExpired(
            deadline = signed.authorization.deadline,
            nowMillis = nowMillis() + PolymarketRelayerDeadline.SEND_MARGIN_MILLIS,
        ) -> {
            TangemLogger.e("Onboarding fast trading: the wallet got ready after the authorization's deadline")
            PolymarketOnboardingFastTrading.NotEnabled
        }
        else -> PolymarketOnboardingFastTrading.Signed(signed.authorization)
    }

    /**
     * The nonce was chosen before the wallet settled. It is not the next one when the approvals it was to follow were
     * never relayed (the wallet proved approved already) or something else took it. Only a nonce read back is proof:
     * an unanswered read hands nothing over.
     */
    private suspend fun isOnNextNonce(signed: SignedAuthorization): Boolean {
        val nonce = withTimeoutOrNull(HANDOVER_NONCE_TIMEOUT_MILLIS) { getRelayerNonce(signed.addresses).getOrNull() }
        val isNext = nonce?.toString() == signed.authorization.nonce
        if (!isNext) {
            val signedFor = signed.authorization.nonce
            TangemLogger.e("Onboarding fast trading: signed for nonce $signedFor, the wallet is on $nonce")
        }
        return isNext
    }

    inner class Device(val sessionKeyAddress: String, val id: String, val name: String) {

        /**
         * @param approvalsNonce the nonce of the approvals signed beside it, which the authorization then follows;
         * `null` when none are signed and it takes the wallet's own nonce
         * @return `null` when nothing can be signed for this run
         */
        suspend fun draft(
            addresses: PolymarketAddresses,
            entry: PolymarketWalletStatus,
            approvalsNonce: BigInteger?,
        ): Draft? {
            val nonce = approvalsNonce?.plus(BigInteger.ONE) ?: walletNonce(addresses, entry) ?: return null
            val now = nowMillis()
            val validUntil = PolymarketSessionKeyCalls.validUntil(now)
            val call = PolymarketSessionKeyCalls.authorize(
                sessionKeyAddress = sessionKeyAddress,
                validUntil = validUntil,
                depositWalletAddress = addresses.depositWalletAddress,
            ).getOrElse { error ->
                TangemLogger.e("Onboarding fast trading: the authorization cannot be built: $error")
                return null
            }
            return Draft(
                device = this,
                validUntil = validUntil,
                payload = PolymarketApprovalsPayload(
                    depositWalletAddress = addresses.depositWalletAddress,
                    nonce = nonce.toString(),
                    deadline = PolymarketRelayerDeadline.fromNow(
                        nowMillis = now,
                        windowSeconds = if (approvalsNonce != null) FOLLOW_UP_WINDOW_SECONDS else WINDOW_SECONDS,
                    ),
                    calls = listOf(call),
                ),
            )
        }
    }

    class Draft(val device: Device, val validUntil: Long, val payload: PolymarketApprovalsPayload) {

        fun signed(addresses: PolymarketAddresses, signature: String) = SignedAuthorization(
            addresses = addresses,
            authorization = PolymarketSessionKeyAuthorization(
                ownerAddress = addresses.ownerAddress,
                depositWalletAddress = addresses.depositWalletAddress,
                sessionKeyAddress = device.sessionKeyAddress,
                deviceId = device.id,
                deviceName = device.name,
                validUntil = validUntil.toString(),
                nonce = payload.nonce,
                deadline = payload.deadline,
                call = payload.calls.single(),
                signature = signature,
            ),
        )
    }

    class SignedAuthorization(val addresses: PolymarketAddresses, val authorization: PolymarketSessionKeyAuthorization)

    private companion object {
        const val WALLET_NONCE_TIMEOUT_MILLIS = 3_000L
        const val HANDOVER_NONCE_TIMEOUT_MILLIS = 10_000L
        const val DEVICE_TIMEOUT_MILLIS = 5_000L
        const val WINDOW_SECONDS = PolymarketRelayerDeadline.WINDOW_SECONDS

        /**
         * The BFF refuses a deadline more than 20 minutes ahead of its own clock, and this one is set by the device's.
         * The minute off keeps a phone running fast from signing an authorization that is refused the moment the
         * approvals settle.
         */
        const val FOLLOW_UP_WINDOW_SECONDS = PolymarketRelayerDeadline.FOLLOW_UP_WINDOW_SECONDS - 60L
    }
}