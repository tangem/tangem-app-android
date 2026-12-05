package com.tangem.features.callprotection.impl.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CallProtectionAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN call protection event WHEN created THEN id matches spec and has no params`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id).isEqualTo(model.expectedId)
        assertThat(event.params).isEmpty()
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = CallProtectionAnalyticsEvent.BannerShown(),
            expectedId = "[Call Protection] Banner Shown",
        ),
        EventModel(
            event = CallProtectionAnalyticsEvent.DescriptionShown(),
            expectedId = "[Call Protection] Description Shown",
        ),
        EventModel(
            event = CallProtectionAnalyticsEvent.GotItClicked(),
            expectedId = "[Call Protection] Button - Got It",
        ),
        EventModel(
            event = CallProtectionAnalyticsEvent.SupportClicked(),
            expectedId = "[Call Protection] Button - Support",
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expectedId: String) {
        override fun toString(): String = expectedId
    }
}