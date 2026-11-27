package com.tangem.domain.wallets.registration

sealed interface WalletLinkError {

    /** The user dismissed the NFC scan or the hot wallet authentication — not a failure to report. */
    data object Cancelled : WalletLinkError

    /** A card of another wallet was scanned. The scan dialog already tells the user, so there is nothing to report. */
    data object WrongCard : WalletLinkError

    /** Twin cards are not registered with the Tangem Auth Service. */
    data object NotSupported : WalletLinkError

    data class Failed(val stage: Stage, val reason: String) : WalletLinkError {

        enum class Stage {
            Register,
            Nonce,
            Prepare,
            Submit,
            Forget,
        }
    }
}