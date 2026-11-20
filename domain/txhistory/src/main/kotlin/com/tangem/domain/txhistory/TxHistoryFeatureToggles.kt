package com.tangem.domain.txhistory

interface TxHistoryFeatureToggles {

    /** The coin history also loads internal transfers, where a Lending withdrawal pays the coin out */
    val isLendingHistoryEnabled: Boolean

    /** Swap details end with an actions row ("Rate experience", "Get help") instead of the inline rating card */
    val isSwapImprovementsPhase5Enabled: Boolean
}