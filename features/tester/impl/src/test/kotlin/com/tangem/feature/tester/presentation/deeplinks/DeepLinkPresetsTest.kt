package com.tangem.feature.tester.presentation.deeplinks

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DeepLinkPresetsTest {

    @ParameterizedTest
    @MethodSource("providePresets")
    fun `GIVEN preset WHEN template read THEN it starts with its registry key`(preset: DeepLinkPreset) {
        assertThat(preset.template).startsWith(preset.key)
    }

    @Test
    fun `GIVEN selected wallet WHEN buildLink THEN wallet id is substituted`() {
        // Act
        val actual = DeepLinkPresets.buildLink(key = "tangem://collectibles", selectedWalletId = "AB12")

        // Assert
        assertThat(actual).isEqualTo("tangem://collectibles?user_wallet_id=AB12")
    }

    @Test
    fun `GIVEN no selected wallet WHEN buildLink THEN placeholder is kept`() {
        // Act
        val actual = DeepLinkPresets.buildLink(key = "tangem://collectibles", selectedWalletId = null)

        // Assert
        assertThat(actual).isEqualTo("tangem://collectibles?user_wallet_id={user_wallet_id}")
    }

    @Test
    fun `GIVEN key without preset WHEN buildLink THEN bare key is returned`() {
        // Act
        val actual = DeepLinkPresets.buildLink(key = "tangem://unknown", selectedWalletId = "AB12")

        // Assert
        assertThat(actual).isEqualTo("tangem://unknown")
    }

    private fun providePresets() = DeepLinkPresets.all.toList()
}