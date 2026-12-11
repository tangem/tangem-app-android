package com.tangem.sdk.api.experiments

interface SimpleRestoreExperiments {

    val isAccessCodeScreensEnabled: Boolean

    val isForgotAccessCodeEnabled: Boolean

    val isActivatedWalletSyncEnabled: Boolean
}