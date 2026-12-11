package com.tangem.sdk.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CardSdkScreensAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a card SDK screen event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            event = CardSdkScreensAnalyticsEvent.Onboarding.ExistingWalletStarted(),
            expected = EventSpec(
                id = "[Onboarding] Onboarding Started",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            event = CardSdkScreensAnalyticsEvent.ExistingWallet.AlreadyActivatedScreenOpened(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Already Activated Screen Opened"),
        ),
        EventModel(
            event = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonActivatedEarlier(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - Activated Earlier"),
        ),
        EventModel(
            event = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonNewWallet(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - New Wallet"),
        ),
        EventModel(
            event = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonClose(),
            expected = EventSpec(id = "[Onboarding / Existing Wallet] Button - Close"),
        ),
        EventModel(
            event = CardSdkScreensAnalyticsEvent.CardSettings.NewAccessCodeScreenOpened(),
            expected = EventSpec(id = "[Settings / Card Settings] New Access Code Screen Opened"),
        ),
    )

    data class EventModel(val event: AnalyticsEvent, val expected: EventSpec)

    data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}