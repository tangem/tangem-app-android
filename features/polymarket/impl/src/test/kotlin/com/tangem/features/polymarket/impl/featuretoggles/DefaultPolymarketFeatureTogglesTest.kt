package com.tangem.features.polymarket.impl.featuretoggles

import com.google.common.truth.Truth.assertThat
import com.tangem.core.configtoggle.FeatureToggles
import com.tangem.core.configtoggle.feature.FeatureTogglesManager
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPolymarketFeatureTogglesTest {

    private val featureTogglesManager: FeatureTogglesManager = mockk()

    private val toggles = DefaultPolymarketFeatureToggles(featureTogglesManager)

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggles WHEN crypto up down is read THEN it follows its own toggle alone`(
        model: CryptoUpDownModel,
    ) {
        // Arrange
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1700_POLYMARKET_PHASE_TWO_ENABLED)
        } returns model.isPhaseTwoOn
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1881_POLYMARKET_FAST_ORDERS_ENABLED)
        } returns model.isFastOrdersOn
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1996_POLYMARKET_CRYPTO_UP_DOWN_ENABLED)
        } returns model.isCryptoUpDownOn

        // Act
        val actual = toggles.isPolymarketCryptoUpDownEnabled

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @CsvSource("true, false", "false, true")
    fun `GIVEN other toggles in the opposite state WHEN event charts is read THEN it follows its own toggle alone`(
        isEventChartsOn: Boolean,
        areOtherTogglesOn: Boolean,
    ) {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(any()) } returns areOtherTogglesOn
        every {
            featureTogglesManager.isFeatureEnabled(FeatureToggles.TWI_1912_POLYMARKET_EVENT_CHARTS_ENABLED)
        } returns isEventChartsOn

        // Act
        val actual = toggles.isPolymarketEventChartsEnabled

        // Assert
        assertThat(actual).isEqualTo(isEventChartsOn)
    }

    @ParameterizedTest
    @CsvSource(
        "PhaseTwo, true",
        "PhaseTwo, false",
        "FastOrders, true",
        "FastOrders, false",
        "Sports, true",
        "Sports, false",
        "SoccerMatch, true",
        "SoccerMatch, false",
        "AmericanFootballMatch, true",
        "AmericanFootballMatch, false",
    )
    fun `GIVEN other toggles in the opposite state WHEN a toggle is read THEN it follows its own key alone`(
        ownToggle: OwnToggle,
        isOn: Boolean,
    ) {
        // Arrange
        every { featureTogglesManager.isFeatureEnabled(any()) } returns !isOn
        every { featureTogglesManager.isFeatureEnabled(ownToggle.key) } returns isOn

        // Act
        val actual = ownToggle.read(toggles)

        // Assert
        assertThat(actual).isEqualTo(isOn)
    }

    enum class OwnToggle(val key: FeatureToggles, val read: (DefaultPolymarketFeatureToggles) -> Boolean) {
        PhaseTwo(FeatureToggles.TWI_1700_POLYMARKET_PHASE_TWO_ENABLED, { it.isPolymarketPhaseTwoEnabled }),
        FastOrders(FeatureToggles.TWI_1881_POLYMARKET_FAST_ORDERS_ENABLED, { it.isPolymarketFastOrdersEnabled }),
        Sports(FeatureToggles.TWI_1880_POLYMARKET_SPORTS_ENABLED, { it.isPolymarketSportsEnabled }),
        SoccerMatch(FeatureToggles.TWI_1882_POLYMARKET_SOCCER_MATCH_ENABLED, { it.isPolymarketSoccerMatchEnabled }),
        AmericanFootballMatch(
            FeatureToggles.TWI_1882_POLYMARKET_AMERICAN_FOOTBALL_MATCH_ENABLED,
            { it.isPolymarketAmericanFootballMatchEnabled },
        ),
    }

    data class CryptoUpDownModel(
        val isPhaseTwoOn: Boolean,
        val isFastOrdersOn: Boolean,
        val isCryptoUpDownOn: Boolean,
        val expected: Boolean,
    )

    private fun provideTestModels() = listOf(
        CryptoUpDownModel(isPhaseTwoOn = true, isFastOrdersOn = true, isCryptoUpDownOn = true, expected = true),
        CryptoUpDownModel(isPhaseTwoOn = false, isFastOrdersOn = false, isCryptoUpDownOn = true, expected = true),
        CryptoUpDownModel(isPhaseTwoOn = false, isFastOrdersOn = true, isCryptoUpDownOn = true, expected = true),
        CryptoUpDownModel(isPhaseTwoOn = true, isFastOrdersOn = false, isCryptoUpDownOn = true, expected = true),
        CryptoUpDownModel(isPhaseTwoOn = true, isFastOrdersOn = true, isCryptoUpDownOn = false, expected = false),
    )
}