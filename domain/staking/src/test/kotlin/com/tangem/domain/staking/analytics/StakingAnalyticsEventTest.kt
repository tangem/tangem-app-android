package com.tangem.domain.staking.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StakingAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source WHEN StakingInfoScreenOpened created THEN Source sent only when present`(model: InfoModel) {
        // Act
        val event = StakingAnalyticsEvent.StakingInfoScreenOpened(validatorsCount = 3, source = model.source)

        // Assert
        assertThat(event.category).isEqualTo("Staking")
        assertThat(event.event).isEqualTo("Staking Info Screen Opened")
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        InfoModel(
            source = null,
            expectedParams = mapOf("Validators Count" to "3"),
        ),
        InfoModel(
            source = AnalyticsParam.ScreensSources.AllServices,
            expectedParams = mapOf("Validators Count" to "3", "Source" to "All Services"),
        ),
    )

    internal data class InfoModel(
        val source: AnalyticsParam.ScreensSources?,
        val expectedParams: Map<String, String>,
    )
}