package com.tangem.tap.domain.walletregistration

/** Whether a card session binds the cold wallet to the device on the same tap */
internal sealed interface ColdWalletRegistrationMode {

    data object Disabled : ColdWalletRegistrationMode

    /** [shouldForce] registers a wallet whose local registration marker is stale (hot → cold upgrade, backup) */
    data class Enabled(
        val source: BackendAuthAnalyticsEvent.Source,
        val shouldForce: Boolean = false,
    ) : ColdWalletRegistrationMode
}