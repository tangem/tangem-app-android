package com.tangem.features.yield.supply.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class YieldSupplyAnalyticsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN source WHEN EarningScreenInfoOpened created THEN Source sent only when present`(model: InfoModel) {
        // Act
        val event = YieldSupplyAnalytics.EarningScreenInfoOpened(
            token = "USDT",
            blockchain = "Ethereum",
            source = model.source,
        )

        // Assert
        assertThat(event.category).isEqualTo("Earning")
        assertThat(event.event).isEqualTo("Earning Screen Info Opened")
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        InfoModel(
            source = null,
            expectedParams = mapOf("Token" to "USDT", "Blockchain" to "Ethereum"),
        ),
        InfoModel(
            source = AnalyticsParam.ScreensSources.AllServices,
            expectedParams = mapOf("Token" to "USDT", "Blockchain" to "Ethereum", "Source" to "All Services"),
        ),
    )

    internal data class InfoModel(
        val source: AnalyticsParam.ScreensSources?,
        val expectedParams: Map<String, String>,
    )
}