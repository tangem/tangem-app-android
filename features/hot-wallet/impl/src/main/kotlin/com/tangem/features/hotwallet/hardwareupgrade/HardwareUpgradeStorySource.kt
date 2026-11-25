package com.tangem.features.hotwallet.hardwareupgrade

import com.tangem.features.hotwallet.HotWalletEntry
import com.tangem.features.storiesv2.StoryV2Source

internal fun HotWalletEntry.WalletHardwareBackup.Source.toStoryV2Source(): StoryV2Source = when (this) {
    HotWalletEntry.WalletHardwareBackup.Source.UPGRADE_BANNER,
    HotWalletEntry.WalletHardwareBackup.Source.BACKUP,
    -> StoryV2Source.MAIN
    HotWalletEntry.WalletHardwareBackup.Source.PERMANENT_BANNER -> StoryV2Source.PERMANENT_BANNER
    HotWalletEntry.WalletHardwareBackup.Source.WALLET_SETTINGS -> StoryV2Source.WALLET_SETTINGS
}