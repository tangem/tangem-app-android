package com.tangem.sdk.api.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Button
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.InputMethod
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.ResetUnavailableReason
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.SavePasswordTrigger
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Screen
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.SaveResult
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.Trigger
import com.tangem.sdk.passwordmanager.AccessCodeSaveResult
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CardSdkAnalyticsSenderTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)

    private lateinit var analyticsSession: CardSdkAnalyticsSession
    private lateinit var sender: CardSdkAnalyticsSender

    @BeforeEach
    fun setUp() {
        clearMocks(analyticsEventHandler)
        analyticsSession = CardSdkAnalyticsSession(
            appScope = TestAppCoroutineScope(),
            dispatchers = TestingCoroutineDispatcherProvider(),
        )
        sender = CardSdkAnalyticsSender(
            analyticsEventHandler = analyticsEventHandler,
            analyticsSession = analyticsSession,
        )
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a Card SDK event WHEN send THEN the mapped event is sent`(model: MappingModel) {
        // Act
        sender.send(model.sdkEvent)

        // Assert
        if (model.expected == null) {
            verify(exactly = 0) { analyticsEventHandler.send(any()) }
        } else {
            verify(exactly = 1) { analyticsEventHandler.send(model.expected) }
            verify(exactly = 1) { analyticsEventHandler.send(any()) }
        }
    }

    @Test
    fun `GIVEN a session from card settings WHEN send THEN the event carries the Card Settings source`() {
        // Arrange
        startSession(ScreensSources.CardSettings)

        // Act
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(ScreensSources.CardSettings))
        }
    }

    @Test
    fun `GIVEN Already Activated shown WHEN send THEN onboarding starts as Existing Wallet before the screen event`() {
        // Act
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.AlreadyActivated))

        // Assert
        verifyOrder {
            analyticsEventHandler.send(CardSdkScreensAnalyticsEvent.Onboarding.ExistingWalletStarted())
            analyticsEventHandler.send(CardSdkScreensAnalyticsEvent.ExistingWallet.AlreadyActivatedScreenOpened())
        }
    }

    @Test
    fun `GIVEN Already Activated shown WHEN code entered in the same session THEN the Existing Wallet source is used`() {
        // Arrange
        startSession(source = null)
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.AlreadyActivated))

        // Act
        sender.send(CardSdkAnalyticsEvent.AccessCodeSubmitted(InputMethod.Autofill))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AccessCodeAnalyticsEvent.ButtonContinue(
                    source = ScreensSources.ExistingWallet,
                    inputMethod = AccessCodeAnalyticsEvent.InputMethod.Autofill,
                ),
            )
        }
    }

    @Test
    fun `GIVEN Already Activated shown WHEN the session finished THEN the next session has no source`() {
        // Arrange
        val finishSession = startSession(source = null)
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.AlreadyActivated))
        finishSession()
        startSession(source = null)

        // Act
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source = null))
        }
    }

    @Test
    fun `GIVEN a second session started while one is active WHEN it finishes THEN the active session source is kept`() {
        // Arrange
        startSession(ScreensSources.CardSettings)
        val finishRejected = startSession(source = null)
        finishRejected()

        // Act
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(ScreensSources.CardSettings))
        }
    }

    @Test
    fun `GIVEN an unrelated session finished WHEN code entered THEN the Existing Wallet source is kept`() {
        // Arrange
        startSession(source = null)
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.AlreadyActivated))
        val finishUnrelated = startSession(source = null)
        finishUnrelated()

        // Act
        sender.send(CardSdkAnalyticsEvent.AccessCodeRejected(attempt = 1))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                AccessCodeAnalyticsEvent.WrongAccessCode(source = ScreensSources.ExistingWallet, attempt = 1),
            )
        }
    }

    @Test
    fun `GIVEN an event queued before the session finished WHEN it is sent THEN it keeps the session source`() =
        runTest {
            // Arrange
            val session = CardSdkAnalyticsSession(
                appScope = TestAppCoroutineScope(testScope = this),
                dispatchers = createTestingCoroutineDispatcherProvider(),
            )
            val queuedSender = CardSdkAnalyticsSender(analyticsEventHandler, session)
            session.wrap<Unit>(ScreensSources.CardSettings) {}(Unit)

            // Act
            queuedSender.send(CardSdkAnalyticsEvent.AccessCodeAccepted(attempt = 1, inputMethod = InputMethod.Typed))
            advanceUntilIdle()
            queuedSender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode))

            // Assert
            verifyOrder {
                analyticsEventHandler.send(
                    AccessCodeAnalyticsEvent.AccessCodeVerified(
                        source = ScreensSources.CardSettings,
                        attempt = 1,
                        inputMethod = AccessCodeAnalyticsEvent.InputMethod.Typed,
                    ),
                )
                analyticsEventHandler.send(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source = null))
            }
        }

    @Test
    fun `GIVEN a wrapped session callback WHEN the session completes THEN the result is forwarded`() {
        // Arrange
        val results = mutableListOf<String>()
        val onFinished = analyticsSession.wrap<String>(ScreensSources.CardSettings) { results += it }

        // Act
        onFinished("result")

        // Assert
        assertThat(results).containsExactly("result")
    }

    @Test
    fun `GIVEN no session WHEN Already Activated shown THEN later events have no source`() {
        // Arrange
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.AlreadyActivated))

        // Act
        sender.send(CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode))

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source = null))
        }
    }

    private fun provideTestModels() = listOf(
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.EnterAccessCode),
            expected = AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source = null),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ChangeAccessCodeNewCode),
            expected = CardSdkScreensAnalyticsEvent.CardSettings.NewAccessCodeScreenOpened(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesIntro),
            expected = AccessCodeRecoveryAnalyticsEvent.IntroScreenOpened(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesNewCode),
            expected = AccessCodeRecoveryAnalyticsEvent.NewCodeScreenOpened(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesScanTarget),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(
                AccessCodeRecoveryAnalyticsEvent.ScanStep.Target,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesScanBackup),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(
                AccessCodeRecoveryAnalyticsEvent.ScanStep.Backup,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesScanTargetAgain),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanScreenOpened(
                AccessCodeRecoveryAnalyticsEvent.ScanStep.TargetAgain,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ScreenOpened(Screen.ResetCodesCodeChanged),
            expected = AccessCodeRecoveryAnalyticsEvent.CodeChangedScreenOpened(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Finish, Screen.ResetCodesCodeChanged),
            expected = AccessCodeRecoveryAnalyticsEvent.ButtonFinish(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesScanFailed(Screen.ResetCodesScanTarget, errorCode = 50002),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanError(
                step = AccessCodeRecoveryAnalyticsEvent.ScanStep.Target,
                errorCode = 50002,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesScanFailed(Screen.ResetCodesScanBackup, errorCode = 50002),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanError(
                step = AccessCodeRecoveryAnalyticsEvent.ScanStep.Backup,
                errorCode = 50002,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesScanFailed(Screen.ResetCodesScanTargetAgain, errorCode = 50002),
            expected = AccessCodeRecoveryAnalyticsEvent.ScanError(
                step = AccessCodeRecoveryAnalyticsEvent.ScanStep.TargetAgain,
                errorCode = 50002,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesScanFailed(Screen.EnterAccessCode, errorCode = 50002),
            expected = null,
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesUnavailable(ResetUnavailableReason.NoBackup),
            expected = AccessCodeRecoveryAnalyticsEvent.RestoreUnavailable(AccessCodeRecoveryAnalyticsEvent.Reason.NoBackup),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesUnavailable(ResetUnavailableReason.RecoveryDisabled),
            expected = AccessCodeRecoveryAnalyticsEvent.RestoreUnavailable(
                AccessCodeRecoveryAnalyticsEvent.Reason.RecoveryDisabled,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesIntro),
            expected = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(AccessCodeRecoveryAnalyticsEvent.FlowStep.Intro),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesNewCode),
            expected = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(AccessCodeRecoveryAnalyticsEvent.FlowStep.NewCode),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesScanTarget),
            expected = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(AccessCodeRecoveryAnalyticsEvent.FlowStep.Target),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesScanBackup),
            expected = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(AccessCodeRecoveryAnalyticsEvent.FlowStep.Backup),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesScanTargetAgain),
            expected = AccessCodeRecoveryAnalyticsEvent.FlowCanceled(
                AccessCodeRecoveryAnalyticsEvent.FlowStep.TargetAgain,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesCanceled(Screen.ResetCodesCodeChanged),
            expected = null,
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Finish, Screen.EnterAccessCode),
            expected = null,
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.ForgotCode, Screen.EnterAccessCode),
            expected = AccessCodeAnalyticsEvent.ButtonForgotCode(source = null),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Close, Screen.EnterAccessCode),
            expected = AccessCodeAnalyticsEvent.ButtonBack(source = null),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Continue, Screen.ResetCodesIntro),
            expected = AccessCodeRecoveryAnalyticsEvent.IntroButtonContinue(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.ActivatedEarlier, Screen.AlreadyActivated),
            expected = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonActivatedEarlier(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.NewWallet, Screen.AlreadyActivated),
            expected = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonNewWallet(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Close, Screen.AlreadyActivated),
            expected = CardSdkScreensAnalyticsEvent.ExistingWallet.ButtonClose(),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.AccessCodeSubmitted(InputMethod.Typed),
            expected = AccessCodeAnalyticsEvent.ButtonContinue(
                source = null,
                inputMethod = AccessCodeAnalyticsEvent.InputMethod.Typed,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.AccessCodeRejected(attempt = 2),
            expected = AccessCodeAnalyticsEvent.WrongAccessCode(source = null, attempt = 2),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.AccessCodeAccepted(attempt = 3, inputMethod = InputMethod.Autofill),
            expected = AccessCodeAnalyticsEvent.AccessCodeVerified(
                source = null,
                attempt = 3,
                inputMethod = AccessCodeAnalyticsEvent.InputMethod.Autofill,
            ),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ResetCodesStarted,
            expected = AccessCodeRecoveryAnalyticsEvent.FlowStarted(source = null),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.SavePasswordRequested(SavePasswordTrigger.Change, AccessCodeSaveResult.Saved),
            expected = AccessCodeAnalyticsEvent.SavePasswordRequested(Trigger.Change, SaveResult.Saved),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.SavePasswordRequested(
                SavePasswordTrigger.Recovery,
                AccessCodeSaveResult.Dismissed,
            ),
            expected = AccessCodeAnalyticsEvent.SavePasswordRequested(Trigger.Recovery, SaveResult.Dismissed),
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.SavePasswordRequested(SavePasswordTrigger.Change, AccessCodeSaveResult.NotShown),
            expected = null,
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Continue, Screen.EnterAccessCode),
            expected = null,
        ),
        MappingModel(
            sdkEvent = CardSdkAnalyticsEvent.ButtonTapped(Button.Close, Screen.ResetCodesIntro),
            expected = null,
        ),
    )

    data class MappingModel(val sdkEvent: CardSdkAnalyticsEvent, val expected: AnalyticsEvent?)

    private fun startSession(source: ScreensSources?): () -> Unit {
        val onFinished = analyticsSession.wrap<Unit>(source) {}
        return { onFinished(Unit) }
    }
}