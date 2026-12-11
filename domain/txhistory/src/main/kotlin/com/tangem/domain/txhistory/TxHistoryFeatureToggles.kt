package com.tangem.domain.txhistory

interface TxHistoryFeatureToggles {

    /** Swap details show a "Rate experience" button in an actions row instead of the inline rating card */
    val isSwapRateExperienceEnabled: Boolean

    val isSwapGetHelpEnabled: Boolean

    /** XRP history shows the account activation row with the reserve it locked */
    val isAccountActivationEnabled: Boolean

    /** Earn vault operations replace their raw transactions in the token history */
    val isEarnVaultHistoryEnabled: Boolean

    /** The transaction history of a wallet can be exported to a CSV file */
    val isCsvExportEnabled: Boolean
}