package com.tangem.sdk.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.InputMethod
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.SaveResult
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.Trigger
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccessCodeAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an access code event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        EventModel(
            name = "screen opened from existing wallet",
            event = AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Access Code] Enter Access Code Screen Opened",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "screen opened without a source",
            event = AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source = null),
            expected = EventSpec(id = "[Access Code] Enter Access Code Screen Opened"),
        ),
        EventModel(
            name = "continue typed from card settings",
            event = AccessCodeAnalyticsEvent.ButtonContinue(ScreensSources.CardSettings, InputMethod.Typed),
            expected = EventSpec(
                id = "[Access Code] Button - Continue",
                params = mapOf("Source" to "Card Settings", "Input Method" to "Typed"),
            ),
        ),
        EventModel(
            name = "continue autofilled without a source",
            event = AccessCodeAnalyticsEvent.ButtonContinue(source = null, inputMethod = InputMethod.Autofill),
            expected = EventSpec(
                id = "[Access Code] Button - Continue",
                params = mapOf("Input Method" to "Autofill"),
            ),
        ),
        EventModel(
            name = "verified",
            event = AccessCodeAnalyticsEvent.AccessCodeVerified(
                source = ScreensSources.ExistingWallet,
                attempt = 2,
                inputMethod = InputMethod.Autofill,
            ),
            expected = EventSpec(
                id = "[Access Code] Access Code Verified",
                params = mapOf("Source" to "Existing Wallet", "Attempt" to "2", "Input Method" to "Autofill"),
            ),
        ),
        EventModel(
            name = "verified without a source",
            event = AccessCodeAnalyticsEvent.AccessCodeVerified(
                source = null,
                attempt = 1,
                inputMethod = InputMethod.Typed,
            ),
            expected = EventSpec(
                id = "[Access Code] Access Code Verified",
                params = mapOf("Attempt" to "1", "Input Method" to "Typed"),
            ),
        ),
        EventModel(
            name = "wrong access code",
            event = AccessCodeAnalyticsEvent.WrongAccessCode(ScreensSources.CardSettings, attempt = 3),
            expected = EventSpec(
                id = "[Access Code] Error - Wrong Access Code",
                params = mapOf("Source" to "Card Settings", "Attempt" to "3"),
            ),
        ),
        EventModel(
            name = "wrong access code without a source",
            event = AccessCodeAnalyticsEvent.WrongAccessCode(source = null, attempt = 1),
            expected = EventSpec(id = "[Access Code] Error - Wrong Access Code", params = mapOf("Attempt" to "1")),
        ),
        EventModel(
            name = "forgot code",
            event = AccessCodeAnalyticsEvent.ButtonForgotCode(ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Access Code] Button - Forgot Code",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "forgot code without a source",
            event = AccessCodeAnalyticsEvent.ButtonForgotCode(source = null),
            expected = EventSpec(id = "[Access Code] Button - Forgot Code"),
        ),
        EventModel(
            name = "back",
            event = AccessCodeAnalyticsEvent.ButtonBack(ScreensSources.CardSettings),
            expected = EventSpec(id = "[Access Code] Button - Back", params = mapOf("Source" to "Card Settings")),
        ),
        EventModel(
            name = "back without a source",
            event = AccessCodeAnalyticsEvent.ButtonBack(source = null),
            expected = EventSpec(id = "[Access Code] Button - Back"),
        ),
        EventModel(
            name = "save password requested on create, saved",
            event = AccessCodeAnalyticsEvent.SavePasswordRequested(Trigger.Create, SaveResult.Saved),
            expected = EventSpec(
                id = "[Access Code] Save Password Requested",
                params = mapOf("Trigger" to "Create", "Result" to "Saved"),
            ),
        ),
        EventModel(
            name = "save password requested on recovery, dismissed",
            event = AccessCodeAnalyticsEvent.SavePasswordRequested(Trigger.Recovery, SaveResult.Dismissed),
            expected = EventSpec(
                id = "[Access Code] Save Password Requested",
                params = mapOf("Trigger" to "Recovery", "Result" to "Dismissed"),
            ),
        ),
        EventModel(
            name = "save password requested on change, saved",
            event = AccessCodeAnalyticsEvent.SavePasswordRequested(Trigger.Change, SaveResult.Saved),
            expected = EventSpec(
                id = "[Access Code] Save Password Requested",
                params = mapOf("Trigger" to "Change", "Result" to "Saved"),
            ),
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}