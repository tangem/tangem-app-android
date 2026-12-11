package com.tangem.feature.swap

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultSwapFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultSwapFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN max fee coverage toggle WHEN read isMaxFeeCoverageEnabled THEN reflects toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isMaxFeeCoverageEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN Tron gasless transfer toggle WHEN read isTronGaslessTransferEnabled THEN reflects toggle`(
        isEnabled: Boolean,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_20495_SWAP_TRON_GASLESS_TRANSFER_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isTronGaslessTransferEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}