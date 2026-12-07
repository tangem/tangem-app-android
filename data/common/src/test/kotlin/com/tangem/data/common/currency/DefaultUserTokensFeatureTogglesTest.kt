package com.tangem.data.common.currency

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultUserTokensFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultUserTokensFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN user tokens v2 toggle WHEN isUserTokensV2Enabled THEN follows the toggle`(model: Model) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19990_USER_TOKENS_V2_ENABLED)
        } returns model.isToggleOn

        // Act
        val actual = toggles.isUserTokensV2Enabled

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class Model(val isToggleOn: Boolean, val expected: Boolean)

    private fun provideTestModels() = listOf(
        Model(isToggleOn = true, expected = true),
        Model(isToggleOn = false, expected = false),
    )
}