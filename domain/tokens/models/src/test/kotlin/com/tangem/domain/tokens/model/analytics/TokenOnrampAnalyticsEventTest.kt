package com.tangem.domain.tokens.model.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenOnrampAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an onramp event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = TokenOnrampAnalyticsEvent.OnrampStatusOpened(
                tokenSymbol = "BTC",
                provider = "MoonPay",
                fiatCurrency = "USD",
            ),
            expected = EventSpec(
                id = "[Onramp] Onramp Status Opened",
                params = mapOf("Token" to "BTC", "Provider" to "MoonPay", "Currency Type" to "USD"),
            ),
        ),
        EventModel(
            event = TokenOnrampAnalyticsEvent.OnrampStatusChanged(
                tokenSymbol = "BTC",
                status = ExpressAnalyticsStatus.InProgress,
                provider = "MoonPay",
                fiatCurrency = "USD",
            ),
            expected = EventSpec(
                id = "[Onramp] Onramp Status",
                params = mapOf(
                    "Token" to "BTC",
                    "Status" to "In Progress",
                    "Provider" to "MoonPay",
                    "Currency Type" to "USD",
                ),
            ),
        ),
        EventModel(
            event = TokenOnrampAnalyticsEvent.GoToProvider(),
            expected = EventSpec(id = "[Onramp] Button - Go To Provider", params = emptyMap()),
        ),
        EventModel(
            event = TokenOnrampAnalyticsEvent.NoticeKYC(tokenSymbol = "BTC", provider = "MoonPay"),
            expected = EventSpec(
                id = "[Onramp] Notice - KYC",
                params = mapOf("Token" to "BTC", "Provider" to "MoonPay"),
            ),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String>)
}