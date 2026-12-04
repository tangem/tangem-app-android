package com.tangem.features.onramp.selecttoken

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class OnrampOperationAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a buy or sell list event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = OnrampOperationAnalyticsEvent.BuyScreenOpened(),
            expected = EventSpec(id = "[Main Screen] Buy Screen Opened"),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.SellScreenOpened(),
            expected = EventSpec(id = "[Main Screen] Sell Screen Opened"),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.BuyTokenClicked(currencySymbol = "BTC"),
            expected = EventSpec(id = "[Main Screen] Buy Token Clicked", params = mapOf("Token" to "BTC")),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.SellTokenClicked(currencySymbol = "BTC"),
            expected = EventSpec(id = "[Main Screen] Sell Token Clicked", params = mapOf("Token" to "BTC")),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.HotTokenClicked(currencySymbol = "BTC"),
            expected = EventSpec(id = "[Main Screen] Hot Token Clicked", params = mapOf("Token" to "BTC")),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.ButtonClose(source = AnalyticsParam.ScreensSources.Buy),
            expected = EventSpec(id = "[Main Screen] Button - Close", params = mapOf("Source" to "Buy")),
        ),
        EventModel(
            event = OnrampOperationAnalyticsEvent.ButtonClose(source = AnalyticsParam.ScreensSources.Sell),
            expected = EventSpec(id = "[Main Screen] Button - Close", params = mapOf("Source" to "Sell")),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}