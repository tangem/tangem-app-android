package com.tangem.data.common.currency

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultUserTokensFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultUserTokensFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN user tokens v2 toggle WHEN isUserTokensV2Enabled THEN follows the toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19990_USER_TOKENS_V2_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isUserTokensV2Enabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}