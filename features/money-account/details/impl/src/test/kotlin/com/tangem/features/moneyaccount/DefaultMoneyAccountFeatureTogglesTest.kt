package com.tangem.features.moneyaccount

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
internal class DefaultMoneyAccountFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultMoneyAccountFeatureToggles(featureTogglesManager = featureTogglesManager)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN yield mode toggle WHEN isYieldModeEnabled THEN follows the toggle`(
        model: YieldModeModel,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(toggle = FeatureToggles.TWI_1525_MONEY_ACCOUNT_YIELD_MODE_ENABLED)
        } returns model.isYieldModeToggleOn

        // Act
        val actual = toggles.isYieldModeEnabled

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN fee breakdown toggle WHEN isBankWithdrawFeeBreakdownEnabled THEN follows the toggle`(
        isToggleOn: Boolean,
    ) {
        // Arrange
        val toggle = FeatureToggles.AND_20000_BANK_WITHDRAW_FEE_BREAKDOWN_ENABLED
        every { featureTogglesManager.isFeatureEnabled(toggle = toggle) } returns isToggleOn

        // Act
        val actual = toggles.isBankWithdrawFeeBreakdownEnabled

        // Assert
        assertThat(actual).isEqualTo(isToggleOn)
    }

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

    data class YieldModeModel(val isYieldModeToggleOn: Boolean, val expected: Boolean)

    private fun provideTestModels() = listOf(
        YieldModeModel(isYieldModeToggleOn = true, expected = true),
        YieldModeModel(isYieldModeToggleOn = false, expected = false),
    )
}