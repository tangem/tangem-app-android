package com.tangem.domain.txhistory

interface TxHistoryFeatureToggles {

    /** The coin history also loads internal transfers, where a Lending withdrawal pays the coin out */
    val isLendingHistoryEnabled: Boolean

    /** Swap details show a "Rate experience" button in an actions row instead of the inline rating card */
    val isSwapRateExperienceEnabled: Boolean

    /** The swap details sheet offers "Get help", which opens the support chat with the swap's data attached */
    val isSwapGetHelpEnabled: Boolean
}