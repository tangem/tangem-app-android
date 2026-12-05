package com.tangem.features.hotwallet.hardwareupgrade

import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.storiesv2.StoryV2Source

internal fun HotWalletFeatureEntry.WalletHardwareBackup.Source.toStoryV2Source(): StoryV2Source = when (this) {
    HotWalletFeatureEntry.WalletHardwareBackup.Source.UPGRADE_BANNER,
    HotWalletFeatureEntry.WalletHardwareBackup.Source.BACKUP,
    -> StoryV2Source.MAIN
    HotWalletFeatureEntry.WalletHardwareBackup.Source.PERMANENT_BANNER -> StoryV2Source.PERMANENT_BANNER
    HotWalletFeatureEntry.WalletHardwareBackup.Source.WALLET_SETTINGS -> StoryV2Source.WALLET_SETTINGS
}