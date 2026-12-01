package com.tangem.domain.txhistory

interface TxHistoryFeatureToggles {

    /** Swap details show a "Rate experience" button in an actions row instead of the inline rating card */
    val isSwapRateExperienceEnabled: Boolean

    val isSwapGetHelpEnabled: Boolean

    /** Earn vault operations replace their raw transactions in the token history */
    val isEarnVaultHistoryEnabled: Boolean
}