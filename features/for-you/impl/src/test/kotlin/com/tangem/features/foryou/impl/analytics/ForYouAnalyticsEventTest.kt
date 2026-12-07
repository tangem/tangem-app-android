package com.tangem.features.foryou.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ForYouAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = model.event

        // Assert
        assertThat(actual.id).isEqualTo(model.expectedId)
        assertThat(actual.params).isEqualTo(model.expectedParams)
    }

    internal data class EventModel(
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString(): String = expectedId + expectedParams.keys
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = ForYouAnalyticsEvent.PriceBlockShown(token = "BTC", blockchain = "Bitcoin"),
            expectedId = "[For You] Price Block Shown",
            expectedParams = mapOf("Token" to "BTC", "Blockchain" to "Bitcoin"),
        ),
        EventModel(
            event = ForYouAnalyticsEvent.PriceBlockShown(token = "BTC", blockchain = null),
            expectedId = "[For You] Price Block Shown",
            expectedParams = mapOf("Token" to "BTC"),
        ),
    )
}