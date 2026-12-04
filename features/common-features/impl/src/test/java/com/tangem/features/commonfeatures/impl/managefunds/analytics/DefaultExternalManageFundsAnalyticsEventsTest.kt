package com.tangem.features.commonfeatures.impl.managefunds.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents.AddFundsButton
import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents.TransferButton
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultExternalManageFundsAnalyticsEventsTest {

    private val factory = DefaultExternalManageFundsAnalyticsEvents()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a factory call WHEN event built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = factory.addFundsScreenOpened(AnalyticsParam.ScreensSources.Earn),
            expected = EventSpec(id = "[Add Funds] Method Screen Opened", params = mapOf("Source" to "Earn")),
        ),
        EventModel(
            event = factory.addFundsButtonClicked(AddFundsButton.Buy),
            expected = EventSpec(id = "[Add Funds] Button - Buy"),
        ),
        EventModel(
            event = factory.addFundsButtonClicked(AddFundsButton.Swap),
            expected = EventSpec(id = "[Add Funds] Button - Swap"),
        ),
        EventModel(
            event = factory.addFundsButtonClicked(AddFundsButton.Receive),
            expected = EventSpec(id = "[Add Funds] Button - Receive"),
        ),
        EventModel(
            event = factory.transferScreenOpened(AnalyticsParam.ScreensSources.Token),
            expected = EventSpec(id = "[Transfer] Method Screen Opened", params = mapOf("Source" to "Token")),
        ),
        EventModel(
            event = factory.transferButtonClicked(TransferButton.Send),
            expected = EventSpec(id = "[Transfer] Button - Send"),
        ),
        EventModel(
            event = factory.transferButtonClicked(TransferButton.Swap),
            expected = EventSpec(id = "[Transfer] Button - Swap"),
        ),
        EventModel(
            event = factory.transferButtonClicked(TransferButton.SwapAndSend),
            expected = EventSpec(id = "[Transfer] Button - Swap&Send"),
        ),
        EventModel(
            event = factory.transferButtonClicked(TransferButton.Sell),
            expected = EventSpec(id = "[Transfer] Button - Sell"),
        ),
    )

    internal data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}