package com.tangem.tap.domain.walletregistration

import com.tangem.domain.models.scan.ScanResponse
import com.tangem.domain.models.wallet.ColdWalletRegistrationOutcome
import kotlinx.coroutines.CompletableDeferred

/** Whether a card session binds the cold wallet to the device on the same tap */
internal sealed interface ColdWalletRegistrationMode {

    data object Disabled : ColdWalletRegistrationMode

    /** [shouldForce] registers a wallet whose local registration marker is stale (hot → cold upgrade, backup) */
    data class Enabled(
        val source: BackendAuthAnalyticsEvent.Source,
        val shouldForce: Boolean = false,
        val cardContext: ColdRegistrationCardContext = ColdRegistrationCardContext.SelectedWallet,
        val outcome: CompletableDeferred<ColdWalletRegistrationOutcome>? = null,
    ) : ColdWalletRegistrationMode
}

/** Where the registration analytics take the card params (batch, product type, firmware, currency) from */
internal sealed interface ColdRegistrationCardContext {

    /** The card belongs to the selected wallet, whose params every event already gets */
    data object SelectedWallet : ColdRegistrationCardContext

    /** The card isn't the selected wallet yet, and [scanResponse] describes it */
    data class Known(val scanResponse: ScanResponse) : ColdRegistrationCardContext

    /**
     * The card isn't the selected wallet yet, and its params are read off the session card. The product type is
     * resolved from the card alone, which can't tell a Note, so this is only for the wallet cards (backup).
     */
    data object SessionCard : ColdRegistrationCardContext
}