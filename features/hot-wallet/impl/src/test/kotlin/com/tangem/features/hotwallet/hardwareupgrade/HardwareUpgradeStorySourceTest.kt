package com.tangem.features.hotwallet.hardwareupgrade

import com.google.common.truth.Truth.assertThat
import com.tangem.features.hotwallet.HotWalletEntry
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class HardwareUpgradeStorySourceTest {

    @ParameterizedTest
    @EnumSource(HotWalletEntry.WalletHardwareBackup.Source::class)
    fun `GIVEN an upgrade entry point WHEN mapped to the story source THEN the story reports the expected source`(
        source: HotWalletEntry.WalletHardwareBackup.Source,
    ) {
        // Arrange
        val expectedAnalyticsValue = when (source) {
            HotWalletEntry.WalletHardwareBackup.Source.UPGRADE_BANNER -> "Main"
            HotWalletEntry.WalletHardwareBackup.Source.PERMANENT_BANNER -> "Permanent Banner"
            HotWalletEntry.WalletHardwareBackup.Source.WALLET_SETTINGS -> "Wallet Settings"
            HotWalletEntry.WalletHardwareBackup.Source.BACKUP -> "Main"
        }

        // Act
        val actual = source.toStoryV2Source().analyticsValue

        // Assert
        assertThat(actual).isEqualTo(expectedAnalyticsValue)
    }
}