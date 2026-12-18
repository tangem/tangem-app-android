package com.tangem.domain.txhistory

interface TxHistoryFeatureToggles {

    /** XRP history shows the account activation row with the reserve it locked */
    val isAccountActivationEnabled: Boolean

    /** Earn vault operations replace their raw transactions in the token history */
    val isEarnVaultHistoryEnabled: Boolean

    /** The transaction history of a wallet can be exported to a CSV file */
    val isCsvExportEnabled: Boolean
}