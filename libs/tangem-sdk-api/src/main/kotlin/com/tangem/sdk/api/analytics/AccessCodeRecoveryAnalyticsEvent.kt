package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

internal sealed class AccessCodeRecoveryAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Access Code Recovery", event = event, params = params) {

    class FlowStarted(
        source: AnalyticsParam.ScreensSources?,
    ) : AccessCodeRecoveryAnalyticsEvent(
        event = "Flow Started",
        params = source?.let { mapOf(SOURCE to it.value) }.orEmpty(),
    )

    class IntroScreenOpened : AccessCodeRecoveryAnalyticsEvent(event = "Intro Screen Opened")

    class IntroButtonContinue : AccessCodeRecoveryAnalyticsEvent(event = "Intro Button - Continue")

    class NewCodeScreenOpened : AccessCodeRecoveryAnalyticsEvent(event = "New Code Screen Opened")

    class ScanScreenOpened(
        step: ScanStep,
    ) : AccessCodeRecoveryAnalyticsEvent(
        event = "Scan Screen Opened",
        params = mapOf(STEP to step.value),
    )

    class ScanError(
        step: ScanStep,
        errorCode: Int,
    ) : AccessCodeRecoveryAnalyticsEvent(
        event = "Error - Scan",
        params = mapOf(STEP to step.value, ERROR_CODE to "$errorCode"),
    )

    class CodeChangedScreenOpened : AccessCodeRecoveryAnalyticsEvent(event = "Code Changed Screen Opened")

    class ButtonFinish : AccessCodeRecoveryAnalyticsEvent(event = "Button - Finish")

    class FlowCanceled(
        step: FlowStep,
    ) : AccessCodeRecoveryAnalyticsEvent(
        event = "Flow Canceled",
        params = mapOf(STEP to step.value),
    )

    class RestoreUnavailable(
        reason: Reason,
    ) : AccessCodeRecoveryAnalyticsEvent(
        event = "Restore Unavailable",
        params = mapOf(REASON to reason.value),
    )

    enum class Reason(val value: String) {
        NoBackup("no_backup"),
        RecoveryDisabled("recovery_disabled"),
    }

    enum class ScanStep(val value: String) {
        Target("Target"),
        Backup("Backup"),
        TargetAgain("Target Again"),
    }

    enum class FlowStep(val value: String) {
        Intro("Intro"),
        NewCode("New Code"),
        Target("Target"),
        Backup("Backup"),
        TargetAgain("Target Again"),
    }
}

private const val SOURCE = "Source"
private const val STEP = "Step"
private const val ERROR_CODE = "Error Code"
private const val REASON = "Reason"