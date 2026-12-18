package com.tangem.sdk.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.api.analytics.AccessCodeRecoveryAnalyticsEvent.FlowStep
import com.tangem.sdk.api.analytics.AccessCodeRecoveryAnalyticsEvent.Reason
import com.tangem.sdk.api.analytics.AccessCodeRecoveryAnalyticsEvent.ScanStep
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AccessCodeRecoveryAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an access code recovery event WHEN built THEN id and params match the spec`(model: EventModel) {
        // Act
        val actual = EventSpec(id = model.event.id, params = model.event.params)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        EventModel(
            name = "flow started from existing wallet",
            event = AccessCodeRecoveryAnalyticsEvent.FlowStarted(ScreensSources.ExistingWallet),
            expected = EventSpec(
                id = "[Access Code Recovery] Flow Started",
                params = mapOf("Source" to "Existing Wallet"),
            ),
        ),
        EventModel(
            name = "flow started from card settings",
            event = AccessCodeRecoveryAnalyticsEvent.FlowStarted(ScreensSources.CardSettings),
            expected = EventSpec(
                id = "[Access Code Recovery] Flow Started",
                params = mapOf("Source" to "Card Settings"),
            ),
        ),
        EventModel(
            name = "flow started without source",
            event = AccessCodeRecoveryAnalyticsEvent.FlowStarted(source = null),
            expected = EventSpec(id = "[Access Code Recovery] Flow Started"),
        ),
        EventModel(
            name = "intro screen opened",
            event = AccessCodeRecoveryAnalyticsEvent.IntroScreenOpened(),
            expected = EventSpec(id = "[Access Code Recovery] Intro Screen Opened"),
        ),
        EventModel(
            name = "intro continue",
            event = AccessCodeRecoveryAnalyticsEvent.IntroButtonContinue(),
            expected = EventSpec(id = "[Access Code Recovery] Intro Button - Continue"),
        ),
        EventModel(
            name = "new code screen opened",
            event = AccessCodeRecoveryAnalyticsEvent.NewCodeScreenOpened(),
            expected = EventSpec(id = "[Access Code Recovery] New Code Screen Opened"),
        ),
        EventModel(
            name = "scan screen opened on target",
            event = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(ScanStep.Target),
            expected = EventSpec(id = "[Access Code Recovery] Scan Screen Opened", params = mapOf("Step" to "Target")),
        ),
        EventModel(
            name = "scan screen opened on backup",
            event = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(ScanStep.Backup),
            expected = EventSpec(id = "[Access Code Recovery] Scan Screen Opened", params = mapOf("Step" to "Backup")),
        ),
        EventModel(
            name = "scan screen opened on target again",
            event = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(ScanStep.TargetAgain),
            expected = EventSpec(
                id = "[Access Code Recovery] Scan Screen Opened",
                params = mapOf("Step" to "Target Again"),
            ),
        ),
        EventModel(
            name = "scan error",
            event = AccessCodeRecoveryAnalyticsEvent.ScanError(step = ScanStep.Backup, errorCode = 50002),
            expected = EventSpec(
                id = "[Access Code Recovery] Error - Scan",
                params = mapOf("Step" to "Backup", "Error Code" to "50002"),
            ),
        ),
        EventModel(
            name = "code changed screen opened",
            event = AccessCodeRecoveryAnalyticsEvent.CodeChangedScreenOpened(),
            expected = EventSpec(id = "[Access Code Recovery] Code Changed Screen Opened"),
        ),
        EventModel(
            name = "finish",
            event = AccessCodeRecoveryAnalyticsEvent.ButtonFinish(),
            expected = EventSpec(id = "[Access Code Recovery] Button - Finish"),
        ),
        EventModel(
            name = "canceled on intro",
            event = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(FlowStep.Intro),
            expected = EventSpec(id = "[Access Code Recovery] Flow Canceled", params = mapOf("Step" to "Intro")),
        ),
        EventModel(
            name = "canceled on new code",
            event = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(FlowStep.NewCode),
            expected = EventSpec(id = "[Access Code Recovery] Flow Canceled", params = mapOf("Step" to "New Code")),
        ),
        EventModel(
            name = "canceled on target",
            event = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(FlowStep.Target),
            expected = EventSpec(id = "[Access Code Recovery] Flow Canceled", params = mapOf("Step" to "Target")),
        ),
        EventModel(
            name = "canceled on backup",
            event = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(FlowStep.Backup),
            expected = EventSpec(id = "[Access Code Recovery] Flow Canceled", params = mapOf("Step" to "Backup")),
        ),
        EventModel(
            name = "canceled on target again",
            event = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(FlowStep.TargetAgain),
            expected = EventSpec(
                id = "[Access Code Recovery] Flow Canceled",
                params = mapOf("Step" to "Target Again"),
            ),
        ),
        EventModel(
            name = "restore unavailable without backup",
            event = AccessCodeRecoveryAnalyticsEvent.RestoreUnavailable(Reason.NoBackup),
            expected = EventSpec(
                id = "[Access Code Recovery] Restore Unavailable",
                params = mapOf("Reason" to "no_backup"),
            ),
        ),
        EventModel(
            name = "restore unavailable with recovery disabled",
            event = AccessCodeRecoveryAnalyticsEvent.RestoreUnavailable(Reason.RecoveryDisabled),
            expected = EventSpec(
                id = "[Access Code Recovery] Restore Unavailable",
                params = mapOf("Reason" to "recovery_disabled"),
            ),
        ),
    )

    internal data class EventModel(val name: String, val event: AnalyticsEvent, val expected: EventSpec) {
        override fun toString(): String = name
    }

    internal data class EventSpec(val id: String, val params: Map<String, String> = emptyMap())
}