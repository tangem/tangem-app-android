package com.tangem.tap.domain.walletregistration

import android.util.Base64
import arrow.core.getOrElse
import com.tangem.common.CompletionResult
import com.tangem.common.card.Card
import com.tangem.common.card.FirmwareVersion
import com.tangem.common.core.CardSession
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.domain.models.scan.CardDTO
import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.builder.UserWalletIdBuilder
import com.tangem.domain.wallets.hot.HotWalletAccessor
import com.tangem.hot.sdk.exception.RecentBiometryUnavailableException
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.lib.auth.session.WalletNonce
import com.tangem.lib.auth.session.WalletRegistrar
import com.tangem.lib.auth.session.WalletRegistrationError
import com.tangem.lib.auth.session.WalletRegistrationResult
import com.tangem.operations.read.ReadWalletsListCommand
import com.tangem.tap.common.analytics.paramsInterceptor.CardContextInterceptor
import com.tangem.tap.domain.tasks.product.walletProductType
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.Source
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.CardWalletLinked
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.CardWalletRegistrationFailed
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.Stage
import com.tangem.tap.domain.walletregistration.BackendAuthAnalyticsEvent.WalletRegistrationFailed.WalletType
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.coroutines.resume

/**
 * Single entry point that registers wallets with the Tangem Auth Service. Failures are logged and
 * reported to analytics; a caller that passes an outcome receives the result, others never show it
 * (registration is retried on the next launch / card scan). MOBILE wallets register without UI; COLD wallets attest
 * inside a live card session (no extra tap) and POST after the session closes.
 */
@Suppress("LongParameterList")
class WalletRegistrationLauncher @Inject internal constructor(
    private val walletRegistrar: WalletRegistrar,
    private val mobileSigner: MobileWalletRegistrationSigner,
    private val coldSigner: ColdWalletRegistrationSigner,
    private val hotWalletAccessor: HotWalletAccessor,
    private val appCoroutineScope: AppCoroutineScope,
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val cardContextInterceptorFactory: CardContextInterceptor.Factory,
) {

    /**

     * Never throws (beyond cooperative cancellation) — any unexpected failure is caught and logged,
     * so callers relying on the fire-and-forget contract stay safe.
     */
    internal suspend fun registerMobile(userWallet: UserWallet.Hot, source: Source) {
        runSuspendCatching {
            walletRegistrar.register(
                walletId = userWallet.walletId.toBase64(),
                signer = mobileSigner.signerFor(userWallet),
            ).onRight { result ->
                if (result == WalletRegistrationResult.Registered) sendWalletLinked(source)
            }.onLeft { error ->
                TangemLogger.e("Mobile wallet registration deferred: $error")
                sendRegistrationFailed(
                    walletType = WalletType.Mobile,
                    stage = Stage.Register,
                    error = error,
                    source = source,
                )
            }
        }.onFailure { error ->
            TangemLogger.e("Mobile wallet registration failed", error)
            sendRegistrationFailed(
                walletType = WalletType.Mobile,
                stage = Stage.Register,
                reason = error.toString(),
                source = source,
            )
        }
    }

    /**
     * Catches up the registration of an already-saved MOBILE wallet at unlock time. A protected
     * (Password/Biometry) wallet can only register by signing the nonce with its key, which needs an
     * unlock context. The context is built only from the authentication the user has just passed to
     * unlock — the entered [accessCode], or else the biometric unlock reused by the keystore (a NoPassword
     * wallet needs none) — so the catch-up never asks for authentication of its own. When neither is
     * available (e.g. a Password wallet unlocked biometrically) the registration waits for an access-code
     * unlock. The nonce is requested after the context exists and signed right away, and the context is
     * ALWAYS cleared.
     * Already-registered wallets and a missing device session are skipped up front; a context
     * established elsewhere is reused and left untouched.
     */
    suspend fun registerUnlockedMobileWallet(userWallet: UserWallet.Hot, accessCode: HotAuth.Password? = null) {
        if (walletRegistrar.isRegistered(userWallet.walletId.toBase64())) return
        if (!walletRegistrar.hasActiveSession()) {
            TangemLogger.i("No active session — deferring mobile registration to the next unlock")
            return
        }

        if (hotWalletAccessor.getContextualUnlock(userWallet.hotWalletId) != null) {
            // Another flow already holds a context — reuse it (no prompt) and leave it for its owner.
            registerMobile(userWallet, Source.Unlock)
            return
        }

        try {
            runSuspendCatching {
                when {
                    accessCode != null -> hotWalletAccessor.unlockContextual(userWallet.hotWalletId, accessCode)
                    // A NoPassword wallet opens without any auth, so its context never prompts.
                    userWallet.hotWalletId.authType == HotWalletId.AuthType.NoPassword ->
                        hotWalletAccessor.unlockContextual(userWallet.hotWalletId)
                    else -> hotWalletAccessor.unlockContextualWithRecentBiometry(userWallet.hotWalletId)
                }
            }
                .onFailure { error ->
                    if (error is RecentBiometryUnavailableException) {
                        TangemLogger.i("Deferring mobile registration to access-code unlock: ${error.message}")
                    } else {
                        TangemLogger.e("Failed to establish an unlock context for mobile registration", error)
                    }
                    return
                }
            registerMobile(userWallet, Source.Unlock)
        } finally {
            hotWalletAccessor.clearContextualUnlock(userWallet.hotWalletId)
        }
    }

    /**
     * COLD nonce prefetch used from `CardSessionRunnable.prepare`, which runs before preflight — so no
     * card is available yet. Requests and deciphers the wallet nonce so its (seconds-long) round-trip
     * can complete before the wrapped card command finishes and the in-session signing needs it.
     *
     * No card-based gating here (already-registered / twin): those need the card and are still
     * enforced later in [registerColdInSession] and by the registrar's own idempotency check, so at
     * worst an ineligible or already-registered card wastes a nonce.
     *
     * The caller blocks on this before the tap, so the request is capped at [NONCE_PREFETCH_BUDGET_MS]; past
     * it this tap skips registration (the card binds on a later one). A timeout or a registrar-side failure
     * is logged, reported to analytics and returns `null`; [WalletRegistrar.requestNonce] is total (routes
     * every failure to a `Left`), so this consumes the `Either` directly rather than wrapping it.
     */
    internal suspend fun prefetchColdNonce(source: Source): WalletNonce? {
        val result = withTimeoutOrNull(NONCE_PREFETCH_BUDGET_MS) { walletRegistrar.requestNonce() }
        if (result == null) {
            TangemLogger.e("Cold wallet nonce prefetch timed out after $NONCE_PREFETCH_BUDGET_MS ms")
            sendRegistrationFailed(
                walletType = WalletType.Cold,
                stage = Stage.Nonce,
                reason = NONCE_TIMEOUT_REASON,
                source = source,
            )
            return null
        }
        return result.getOrElse { error ->
            TangemLogger.e("Cold wallet nonce prefetch deferred: $error")
            sendRegistrationFailed(walletType = WalletType.Cold, stage = Stage.Nonce, error = error, source = source)
            null
        }
    }

    /**
     * COLD registration from a [Card] read off an open [session] — applied to any card operation
     * (scan, wallet creation/import, key derivation) so the card is bound to the device on the same
     * NFC tap. Phase 1 ([WalletRegistrar.prepare]) signs the prefetched [nonce] inside the still-open
     * [session] (the card is tapped here); phase 2 (the network POST) is dispatched on
     * [appCoroutineScope] afterwards, so the user doesn't hold the card during the request.
     *
     * Cards outside [isColdRegistrationSupported] (twins) are skipped.
     *
     * [shouldForce] is for a card that took over a mobile wallet's walletId (hot → cold upgrade): the
     * local marker left by the mobile registration would skip it, so the marker is dropped first — even
     * without a [nonce], letting a later scan register the card — and this tap registers regardless of it.
     *
     * [cardContext] tells where the registration events take the card params from.
     */
    internal suspend fun registerColdInSession(
        session: CardSession,
        card: Card,
        nonce: WalletNonce?,
        source: Source,
        shouldForce: Boolean = false,
        cardContext: ColdRegistrationCardContext = ColdRegistrationCardContext.SelectedWallet,
        outcome: CompletableDeferred<ColdWalletRegistrationOutcome>? = null,
    ) {
        if (!CardDTO(card).isColdRegistrationSupported) {
            TangemLogger.i("Cold wallet registration skipped [$source]: twin card")
            outcome?.complete(ColdWalletRegistrationOutcome.Skipped)
            return
        }
        val cardDto = CardDTO(withWalletKeys(session, card, source))
        val walletId = UserWalletIdBuilder.card(cardDto).build()?.toBase64()
        if (walletId == null) {
            TangemLogger.i("Cold wallet registration skipped [$source]: no wallet on the card")
            outcome?.complete(ColdWalletRegistrationOutcome.Skipped)
            return
        }

        if (shouldForce) {
            walletRegistrar.forgetRegistration(walletId)
                .onLeft { TangemLogger.e("Failed to drop the cold wallet registration marker: $it") }
        }
        if (nonce == null) {
            TangemLogger.i("Cold wallet registration skipped [$source]: no nonce, the forced marker is dropped")
            outcome?.complete(ColdWalletRegistrationOutcome.Skipped)
            return
        }

        registerCold(
            session = session,
            card = cardDto,
            walletId = walletId,
            nonce = nonce,
            source = source,
            shouldForce = shouldForce,
            cardParams = cardParams(cardContext, session, cardDto),
            outcome = outcome,
        )
    }

    /** `null` leaves the params to the selected wallet */
    private fun cardParams(
        cardContext: ColdRegistrationCardContext,
        session: CardSession,
        card: CardDTO,
    ): Map<String, String>? {
        val scanResponse = when (cardContext) {
            ColdRegistrationCardContext.SelectedWallet -> return null
            is ColdRegistrationCardContext.Known -> cardContext.scanResponse
            ColdRegistrationCardContext.SessionCard -> ScanResponse(
                card = card,
                productType = card.walletProductType(),
                walletData = session.environment.walletData,
            )
        }
        val params = mutableMapOf<String, String>()
        cardContextInterceptorFactory.create(scanResponse).intercept(params)
        return params
    }

    /**
     * A v8 card withholds the wallet public key until its backup is made, so the card read at preflight has a
     * keyless wallet; once the backup is finalized, the wallets list read from the card carries the key.
     */
    private suspend fun withWalletKeys(session: CardSession, card: Card, source: Source): Card {
        val firstWallet = card.wallets.firstOrNull()
        if (firstWallet == null || firstWallet.publicKey != null ||
            card.firmwareVersion < FirmwareVersion.MultiWalletAvailable
        ) {
            return card
        }

        val result = suspendCancellableCoroutine { continuation ->
            ReadWalletsListCommand().run(session) { if (continuation.isActive) continuation.resume(it) }
        }
        return when (result) {
            is CompletionResult.Success -> card.setWallets(result.data.wallets)
            is CompletionResult.Failure -> {
                TangemLogger.e("Cold wallet registration [$source]: wallets list re-read failed: ${result.error}")
                card
            }
        }
    }

    @Suppress("LongParameterList")
    private suspend fun registerCold(
        session: CardSession,
        card: CardDTO,
        walletId: String,
        nonce: WalletNonce,
        source: Source,
        shouldForce: Boolean,
        cardParams: Map<String, String>?,
        outcome: CompletableDeferred<ColdWalletRegistrationOutcome>?,
    ) {
        val prepared = walletRegistrar.prepare(
            walletId = walletId,
            nonce = nonce,
            signer = coldSigner.signerFor(session, card),
            shouldForce = shouldForce,
        ).getOrElse { error ->
            TangemLogger.e("Cold wallet registration prepare deferred: $error")
            sendColdRegistrationFailed(
                stage = Stage.Prepare,
                reason = error.toString(),
                source = source,
                cardParams = cardParams,
            )
            outcome?.complete(ColdWalletRegistrationOutcome.Failed(reason = error.toString()))
            return
        }
        if (prepared == null) {
            outcome?.complete(ColdWalletRegistrationOutcome.Registered)
            return
        }

        appCoroutineScope.launch {
            runSuspendCatching {
                walletRegistrar.submit(prepared)
                    .onRight { result ->
                        if (result == WalletRegistrationResult.Registered) sendColdWalletLinked(source, cardParams)
                        outcome?.complete(ColdWalletRegistrationOutcome.Registered)
                    }
                    .onLeft { error ->
                        TangemLogger.e("Cold wallet registration submit deferred: $error")
                        sendColdRegistrationFailed(
                            stage = Stage.Submit,
                            reason = error.toString(),
                            source = source,
                            cardParams = cardParams,
                        )
                        outcome?.complete(ColdWalletRegistrationOutcome.Failed(reason = error.toString()))
                    }
            }.onFailure { error ->
                TangemLogger.e("Cold wallet registration submit failed", error)
                sendColdRegistrationFailed(
                    stage = Stage.Submit,
                    reason = error.toString(),
                    source = source,
                    cardParams = cardParams,
                )
                outcome?.complete(ColdWalletRegistrationOutcome.Failed(reason = error.toString()))
            }
        }.invokeOnCompletion { outcome?.complete(ColdWalletRegistrationOutcome.Skipped) }
    }

    /**
     * Launch-time safety net: registers not-yet-registered MOBILE wallets without any UI.
     *
     * Only wallets that can sign **silently** are retried — i.e. [HotWalletId.AuthType.NoPassword].
     * Password/Biometry wallets would pop an unlock prompt (see `DefaultHotWalletAccessor`), which
     * must never happen at startup; those are left to register when a real unlock context exists
     * (e.g. on creation, or the next time the user unlocks them).
     */
    suspend fun retryMobileRegistrations(userWallets: List<UserWallet>) {
        userWallets.asSequence()
            .filterIsInstance<UserWallet.Hot>()
            .filter { it.hotWalletId.authType == HotWalletId.AuthType.NoPassword }
            .forEach { registerMobile(it, Source.AppLaunch) }
    }

    /**
     * Unregisters a wallet from the auth service (e.g. on wallet deletion). Failures are surfaced
     * through the registrar's total [Either] contract and logged here — no `runSuspendCatching`
     * wrapper, because the registrar never throws (it routes every failure to a `Left`).
     */
    suspend fun unregister(userWalletId: UserWalletId) {
        walletRegistrar.unregister(userWalletId.toBase64())
            .onLeft { TangemLogger.e("Wallet unregister deferred: $it") }
    }

    private fun sendWalletLinked(source: Source) {
        analyticsEventHandler.send(BackendAuthAnalyticsEvent.WalletLinked(source))
    }

    private fun sendColdWalletLinked(source: Source, cardParams: Map<String, String>?) {
        if (cardParams == null) {
            sendWalletLinked(source)
        } else {
            analyticsEventHandler.send(CardWalletLinked(source, cardParams))
        }
    }

    private fun sendColdRegistrationFailed(
        stage: Stage,
        reason: String,
        source: Source,
        cardParams: Map<String, String>?,
    ) {
        if (cardParams == null) {
            sendRegistrationFailed(walletType = WalletType.Cold, stage = stage, reason = reason, source = source)
        } else {
            analyticsEventHandler.send(
                CardWalletRegistrationFailed(stage = stage, reason = reason, source = source, cardParams = cardParams),
            )
        }
    }

    private fun sendRegistrationFailed(
        walletType: WalletType,
        stage: Stage,
        error: WalletRegistrationError,
        source: Source,
    ) {
        sendRegistrationFailed(walletType = walletType, stage = stage, reason = error.toString(), source = source)
    }

    private fun sendRegistrationFailed(walletType: WalletType, stage: Stage, reason: String, source: Source) {
        analyticsEventHandler.send(
            WalletRegistrationFailed(walletType = walletType, stage = stage, reason = reason, source = source),
        )
    }

    private fun UserWalletId.toBase64(): String = Base64.encodeToString(value, Base64.NO_WRAP)

    private companion object {
        const val NONCE_PREFETCH_BUDGET_MS = 5_000L
        const val NONCE_TIMEOUT_REASON = "Timeout"
    }
}