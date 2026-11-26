package com.tangem.features.hotwallet.hardwareupgrade

import com.google.common.truth.Truth.assertThat
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

internal class HardwareUpgradeStorySourceTest {

    @ParameterizedTest
    @EnumSource(HotWalletFeatureEntry.WalletHardwareBackup.Source::class)
    fun `GIVEN an upgrade entry point WHEN mapped to the story source THEN the story reports the expected source`(
        source: HotWalletFeatureEntry.WalletHardwareBackup.Source,
    ) {
        // Arrange
        val expectedAnalyticsValue = when (source) {
            HotWalletFeatureEntry.WalletHardwareBackup.Source.UPGRADE_BANNER -> "Main"
            HotWalletFeatureEntry.WalletHardwareBackup.Source.PERMANENT_BANNER -> "Permanent Banner"
            HotWalletFeatureEntry.WalletHardwareBackup.Source.WALLET_SETTINGS -> "Wallet Settings"
            HotWalletFeatureEntry.WalletHardwareBackup.Source.BACKUP -> "Main"
        }

        // Act
        val actual = source.toStoryV2Source().analyticsValue

        // Assert
        assertThat(actual).isEqualTo(expectedAnalyticsValue)
    }
}