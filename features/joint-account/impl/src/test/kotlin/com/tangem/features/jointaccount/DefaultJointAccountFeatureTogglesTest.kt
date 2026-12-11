package com.tangem.features.jointaccount

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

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

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN short flow toggle WHEN isJointShortFlowEnabled THEN follows the toggle`(isToggleOn: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1934_JOINT_SHORT_FLOW_ENABLED)
        } returns isToggleOn

        // Act
        val actual = toggles.isJointShortFlowEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleOn)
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