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
    fun `GIVEN joint account and yield mode toggles WHEN isJointAccountYieldModeEnabled THEN on only when both are on`(
        model: YieldModeModel,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1611_JOINT_ACCOUNT_ENABLED)
        } returns model.isJointAccountToggleOn
        every {
            featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1785_JOINT_ACCOUNT_YIELD_MODE_ENABLED)
        } returns model.isYieldModeToggleOn

        // Act
        val actual = toggles.isJointAccountYieldModeEnabled

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    data class YieldModeModel(
        val isJointAccountToggleOn: Boolean,
        val isYieldModeToggleOn: Boolean,
        val expected: Boolean,
    )

    private fun provideTestModels() = listOf(
        YieldModeModel(isJointAccountToggleOn = true, isYieldModeToggleOn = true, expected = true),
        YieldModeModel(isJointAccountToggleOn = true, isYieldModeToggleOn = false, expected = false),
        YieldModeModel(isJointAccountToggleOn = false, isYieldModeToggleOn = true, expected = false),
        YieldModeModel(isJointAccountToggleOn = false, isYieldModeToggleOn = false, expected = false),
    )
}