package com.tangem.domain.polymarket.model

/** Progress of an onboarding run: every value is a decision already taken, not a status to interpret. */
sealed interface PolymarketOnboardingProgress {

    data object AwaitingSignature : PolymarketOnboardingProgress

    /** The backend is executing [status]. */
    data class Working(val status: PolymarketWalletStatus) : PolymarketOnboardingProgress

    /**
     * Terminal: the wallet is onboarded and the credentials are stored.
     * [isNewAccount] is false when the backend already reported READY_TO_TRADE at the start of this run, or when
     * the wallet had been confirmed onboarded before it (a re-approval after the backend demoted it).
     */
    data class Ready(
        val isNewAccount: Boolean,
        val fastTrading: PolymarketOnboardingFastTrading = PolymarketOnboardingFastTrading.NotRequested,
    ) : PolymarketOnboardingProgress

    /** Terminal: [isRetryable] tells whether starting another run can plausibly succeed. */
    data class Failed(
        val error: PolymarketOnboardingError,
        val isRetryable: Boolean,
    ) : PolymarketOnboardingProgress
}