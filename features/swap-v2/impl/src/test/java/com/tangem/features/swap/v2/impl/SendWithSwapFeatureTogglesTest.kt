package com.tangem.features.swap.v2.impl

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

internal class SendWithSwapFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = SendWithSwapFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN fee for sent amount toggle WHEN read isFeeForSentAmountEnabled THEN reflects toggle`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isFeeForSentAmountEnabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }
}