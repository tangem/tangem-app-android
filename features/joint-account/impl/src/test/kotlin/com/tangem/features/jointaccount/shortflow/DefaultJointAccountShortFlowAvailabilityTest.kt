package com.tangem.features.jointaccount.shortflow

import com.google.common.truth.Truth.assertThat
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultJointAccountShortFlowAvailabilityTest {

    private val featureToggles: JointAccountFeatureToggles = mockk()

    private val availability = DefaultJointAccountShortFlowAvailability(featureToggles = featureToggles)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN short flow toggle WHEN isAvailable THEN follows the toggle`(isToggleOn: Boolean) {
        // Arrange
        every { featureToggles.isJointShortFlowEnabled } returns isToggleOn

        // Act
        val actual = availability.isAvailable

        // Assert
        assertThat(actual).isEqualTo(isToggleOn)
    }
}