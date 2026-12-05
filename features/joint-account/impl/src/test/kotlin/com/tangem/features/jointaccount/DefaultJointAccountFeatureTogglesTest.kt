package com.tangem.features.jointaccount

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultJointAccountFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultJointAccountFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN yield mode toggle WHEN isJointAccountYieldModeEnabled THEN follows the toggle`(
        model: YieldModeModel,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1785_JOINT_ACCOUNT_YIELD_MODE_ENABLED)
        } returns model.isYieldModeToggleOn

        // Act
        val actual = toggles.isJointAccountYieldModeEnabled

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class YieldModeModel(
        val isYieldModeToggleOn: Boolean,
        val expected: Boolean,
    )

    private fun provideTestModels() = listOf(
        YieldModeModel(isYieldModeToggleOn = true, expected = true),
        YieldModeModel(isYieldModeToggleOn = false, expected = false),
    )
}