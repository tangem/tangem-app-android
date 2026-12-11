package com.tangem.store.features.shop.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultShopFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultShopFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the extra promo codes toggle WHEN isExtraPromoCodesEnabled read THEN it follows the toggle`(
        isEnabled: Boolean,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1940_SHOP_EXTRA_PROMO_CODES_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isExtraPromoCodesEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}