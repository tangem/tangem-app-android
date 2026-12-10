package com.tangem.data.staking.toggles

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.domain.staking.model.StakingIntegrationID
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultStakingFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()
    private val toggles = DefaultStakingFeatureToggles(featureTogglesManager = featureTogglesManager)

    @BeforeEach
    fun resetMocks() {
        clearMocks(featureTogglesManager)
    }

    @Test
    fun `GIVEN P2PEthPool id WHEN isIntegrationEnabled THEN true without reading toggles`() {
        // Act & Assert
        assertThat(toggles.isIntegrationEnabled(StakingIntegrationID.P2PEthPool)).isTrue()

        // Assert
        verify(exactly = 0) { featureTogglesManager.isFeatureEnabled(any()) }
    }

    @Test
    fun `GIVEN every StakeKit Coin id WHEN isIntegrationEnabled THEN true without reading toggles`() {
        // Act & Assert
        StakingIntegrationID.StakeKit.Coin.entries.forEach { coin ->
            assertThat(toggles.isIntegrationEnabled(coin)).isTrue()
        }

        // Assert
        verify(exactly = 0) { featureTogglesManager.isFeatureEnabled(any()) }
    }

    @Test
    fun `GIVEN every StakeKit EthereumToken id WHEN isIntegrationEnabled THEN true without reading toggles`() {
        // Act & Assert
        StakingIntegrationID.StakeKit.EthereumToken.entries.forEach { token ->
            assertThat(toggles.isIntegrationEnabled(token)).isTrue()
        }

        // Assert
        verify(exactly = 0) { featureTogglesManager.isFeatureEnabled(any()) }
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN v2 toggle WHEN isTransactionValidationV2Enabled THEN returns its value`(isEnabled: Boolean) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_16409_STAKING_TX_VALIDATION_V2_ENABLED)
        } returns isEnabled

        // Act
        val actual = toggles.isTransactionValidationV2Enabled

        // Assert
        assertThat(actual).isEqualTo(isEnabled)
    }

    @Test
    fun `GIVEN v2 toggle changed WHEN isTransactionValidationV2Enabled read twice THEN returns current value`() {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.AND_16409_STAKING_TX_VALIDATION_V2_ENABLED)
        } returnsMany listOf(false, true)

        // Act
        val first = toggles.isTransactionValidationV2Enabled
        val second = toggles.isTransactionValidationV2Enabled

        // Assert
        assertThat(listOf(first, second)).containsExactly(false, true).inOrder()
    }
}