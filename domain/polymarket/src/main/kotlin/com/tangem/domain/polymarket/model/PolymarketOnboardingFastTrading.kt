package com.tangem.domain.polymarket.model

/** What an onboarding run did about fast trading, which it can authorize in the tap it already takes. */
sealed interface PolymarketOnboardingFastTrading {

    data object NotRequested : PolymarketOnboardingFastTrading

    /** Asked for, but the run signed no authorization or the signed one is too late to send. */
    data object NotEnabled : PolymarketOnboardingFastTrading

    /** Signed on the nonce the wallet has now that it is ready to trade. Nothing was sent yet. */
    data class Signed(val authorization: PolymarketSessionKeyAuthorization) : PolymarketOnboardingFastTrading {

        /** The run's progress is logged: a signature that can still be sent must stay out of the log. */
        override fun toString(): String = "Signed(nonce=${authorization.nonce}, deadline=${authorization.deadline})"
    }
}