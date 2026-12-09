package com.tangem.feature.tokendetails.offramp.usdaccount

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultUsdAccountSellFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultUsdAccountSellFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN USD Account Sell toggle WHEN isUsdAccountSellEnabled THEN follows the toggle`(isToggleOn: Boolean) {
        // Arrange
        val toggle = FeatureToggles.TWI_1979_OFFRAMP_USD_ACCOUNT_ENABLED
        every { featureTogglesManager.isFeatureEnabled(toggle = toggle) } returns isToggleOn

        // Act
        val actual = toggles.isUsdAccountSellEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleOn)
    }
}