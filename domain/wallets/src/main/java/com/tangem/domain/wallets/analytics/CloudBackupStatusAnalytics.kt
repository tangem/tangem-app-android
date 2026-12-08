package com.tangem.domain.wallets.analytics

import com.tangem.domain.cloudbackup.models.CloudBackupStatus

fun CloudBackupStatus.toAnalyticsState(): WalletSettingsAnalyticEvents.CloudBackupState = when (this) {
    CloudBackupStatus.Incomplete -> WalletSettingsAnalyticEvents.CloudBackupState.Incomplete
    CloudBackupStatus.Done -> WalletSettingsAnalyticEvents.CloudBackupState.Done
    CloudBackupStatus.ActionRequired -> WalletSettingsAnalyticEvents.CloudBackupState.ActionRequired
}