package com.tangem.feature.swap.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class StoriesEventsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap stories event WHEN built THEN id and params follow the spec`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id to event.params).isEqualTo(model.expectedId to model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "GIVEN stories watched WHEN swap stories THEN source and watched count",
            event = StoriesEvents.SwapStories(source = "Main", watchCount = "3"),
            expectedId = "[Stories] Swap Stories",
            expectedParams = mapOf("Source" to "Main", "Watched" to "3"),
        ),
        EventModel(
            name = "GIVEN story failed to load WHEN error THEN type",
            event = StoriesEvents.Error(type = "first_time_swap"),
            expectedId = "[Stories] Error",
            expectedParams = mapOf("Type" to "first_time_swap"),
        ),
    )

    data class EventModel(
        val name: String,
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString() = name
    }
}