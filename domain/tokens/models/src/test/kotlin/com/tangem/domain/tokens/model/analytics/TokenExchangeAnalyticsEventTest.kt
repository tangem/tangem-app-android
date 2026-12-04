package com.tangem.domain.tokens.model.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenExchangeAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an exchange event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = TokenExchangeAnalyticsEvent.CexTxStatusOpened(token = "ETH", provider = "ChangeNOW"),
            expected = EventSpec(
                id = "[Token] Swap Status Opened",
                params = mapOf("Token" to "ETH", "Provider" to "ChangeNOW"),
            ),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.CexTxStatusChanged(
                token = "ETH",
                status = ExpressAnalyticsStatus.FailTx,
                provider = "ChangeNOW",
            ),
            expected = EventSpec(
                id = "[Token] Swap Status",
                params = mapOf("Token" to "ETH", "Status" to "Fail tx", "Provider" to "ChangeNOW"),
            ),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.GoToProviderStatus(token = "ETH"),
            expected = goToProvider(place = "Status"),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.GoToProviderKYC(token = "ETH"),
            expected = goToProvider(place = "KYC"),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.GoToProviderFail(token = "ETH"),
            expected = goToProvider(place = "Fail"),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.GoToProviderLongTime(token = "ETH"),
            expected = goToProvider(place = "LongTime"),
        ),
        EventModel(
            event = TokenExchangeAnalyticsEvent.LongTimeTransaction(token = "ETH", provider = "ChangeNOW"),
            expected = EventSpec(
                id = "[Token] Notice - Long Time Transaction",
                params = mapOf("Token" to "ETH", "Provider" to "ChangeNOW"),
            ),
        ),
    )

    private fun goToProvider(place: String) = EventSpec(
        id = "[Token] Button - Go To Provider",
        params = mapOf("Token" to "ETH", "Place" to place),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String>)
}