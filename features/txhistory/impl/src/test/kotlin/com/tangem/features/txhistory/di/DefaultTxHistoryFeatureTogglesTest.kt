package com.tangem.features.txhistory.di

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultTxHistoryFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultTxHistoryFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN CSV export toggle WHEN read isCsvExportEnabled THEN reflects toggle`(isCsvExportEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19852_CSV_EXPORT_ENABLED)
        } returns isCsvExportEnabled

        // Act
        val actual = toggles.isCsvExportEnabled

        // Assert
        assertThat(actual).isEqualTo(isCsvExportEnabled)
    }

    @Test
    fun `GIVEN toggle changes between reads WHEN read isCsvExportEnabled twice THEN each read is current`() {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19852_CSV_EXPORT_ENABLED)
        } returnsMany listOf(false, true)

        // Act
        val first = toggles.isCsvExportEnabled
        val second = toggles.isCsvExportEnabled

        // Assert
        assertThat(listOf(first, second)).containsExactly(false, true).inOrder()
    }
}