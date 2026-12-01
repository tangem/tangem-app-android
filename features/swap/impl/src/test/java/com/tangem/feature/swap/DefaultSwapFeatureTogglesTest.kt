package com.tangem.feature.swap

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultSwapFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultSwapFeatureToggles(featureTogglesManager)

    @Test
    fun `GIVEN Solana gasless toggle enabled WHEN read isSolanaGaslessEnabled THEN true`() {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_18247_SOLANA_GASLESS_ENABLED)
        } returns true

        // Act
        val actual = toggles.isSolanaGaslessEnabled

        // Assert
        assertThat(actual).isTrue()
    }

    @Test
    fun `GIVEN Solana gasless toggle disabled WHEN read isSolanaGaslessEnabled THEN false`() {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_18247_SOLANA_GASLESS_ENABLED)
        } returns false

        // Act
        val actual = toggles.isSolanaGaslessEnabled

        // Assert
        assertThat(actual).isFalse()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN Solana gasless rent toggle WHEN read isSolanaGaslessRentEnabled THEN reflects toggle`(
        isRentEnabled: Boolean,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19141_SOLANA_GASLESS_RENT_ENABLED)
        } returns isRentEnabled

        // Act
        val actual = toggles.isSolanaGaslessRentEnabled

        // Assert
        assertThat(actual).isEqualTo(isRentEnabled)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN Solana gasless min amount toggle WHEN read isSolanaGaslessMinSwapAmountEnabled THEN reflects toggle`(
        isEnabled: Boolean,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1984_SOLANA_GASLESS_MIN_SWAP_AMOUNT_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isSolanaGaslessMinSwapAmountEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }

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
    fun `GIVEN toggle WHEN read isSwapFromAmountBeforeToEnabled THEN reflects toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19147_SWAP_FROM_AMOUNT_BEFORE_TO_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isSwapFromAmountBeforeToEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN liquidity impact toggle WHEN read isSwapLiquidityImpactEnabled THEN reflects toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_19148_SWAP_LIQUIDITY_IMPACT_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isSwapLiquidityImpactEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}