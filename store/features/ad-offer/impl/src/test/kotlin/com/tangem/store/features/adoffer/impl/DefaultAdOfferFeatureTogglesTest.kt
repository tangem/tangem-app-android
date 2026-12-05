package com.tangem.store.features.adoffer.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class DefaultAdOfferFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultAdOfferFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN the ad link offer toggle WHEN isAdLinkOfferEnabled read THEN it follows the toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1900_AD_LINK_OFFER_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isAdLinkOfferEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}