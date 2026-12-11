package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

sealed class AccessCodeAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Access Code", event = event, params = params) {

    class EnterAccessCodeScreenOpened(
        source: AnalyticsParam.ScreensSources?,
    ) : AccessCodeAnalyticsEvent(
        event = "Enter Access Code Screen Opened",
        params = sourceParams(source),
    )

    class ButtonContinue(
        source: AnalyticsParam.ScreensSources?,
        inputMethod: InputMethod,
    ) : AccessCodeAnalyticsEvent(
        event = "Button - Continue",
        params = sourceParams(source) + (INPUT_METHOD to inputMethod.value),
    )

    class AccessCodeVerified(
        source: AnalyticsParam.ScreensSources?,
        attempt: Int,
        inputMethod: InputMethod,
    ) : AccessCodeAnalyticsEvent(
        event = "Access Code Verified",
        params = sourceParams(source) + mapOf(ATTEMPT to "$attempt", INPUT_METHOD to inputMethod.value),
    )

    class WrongAccessCode(
        source: AnalyticsParam.ScreensSources?,
        attempt: Int,
    ) : AccessCodeAnalyticsEvent(
        event = "Error - Wrong Access Code",
        params = sourceParams(source) + (ATTEMPT to "$attempt"),
    )

    class ButtonForgotCode(
        source: AnalyticsParam.ScreensSources?,
    ) : AccessCodeAnalyticsEvent(
        event = "Button - Forgot Code",
        params = sourceParams(source),
    )

    class ButtonBack(
        source: AnalyticsParam.ScreensSources?,
    ) : AccessCodeAnalyticsEvent(
        event = "Button - Back",
        params = sourceParams(source),
    )

    class SavePasswordRequested(
        trigger: Trigger,
        result: SaveResult,
    ) : AccessCodeAnalyticsEvent(
        event = "Save Password Requested",
        params = mapOf(TRIGGER to trigger.value, RESULT to result.value),
    ) {

        enum class Trigger(val value: String) {
            Create("Create"),
            Recovery("Recovery"),
            Change("Change"),
        }

        enum class SaveResult(val value: String) {
            Saved("Saved"),
            Dismissed("Dismissed"),
        }
    }

    enum class InputMethod(val value: String) {
        Typed("Typed"),
        Autofill("Autofill"),
    }
}

private fun sourceParams(source: AnalyticsParam.ScreensSources?): Map<String, String> =
    source?.let { mapOf(SOURCE to it.value) }.orEmpty()

private const val SOURCE = "Source"
private const val INPUT_METHOD = "Input Method"
private const val ATTEMPT = "Attempt"
private const val TRIGGER = "Trigger"
private const val RESULT = "Result"