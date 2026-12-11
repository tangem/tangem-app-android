package com.tangem.features.moneyaccount

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultMoneyAccountFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultMoneyAccountFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN eur toggle WHEN isEurEnabled THEN follows the toggle`(isToggleOn: Boolean) {
        // Arrange
        val toggle = FeatureToggles.AND_20274_MONEY_ACCOUNT_EUR_ENABLED
        every { featureTogglesManager.isFeatureEnabled(toggle = toggle) } returns isToggleOn

        // Act
        val actual = toggles.isEurEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleOn)
    }
}