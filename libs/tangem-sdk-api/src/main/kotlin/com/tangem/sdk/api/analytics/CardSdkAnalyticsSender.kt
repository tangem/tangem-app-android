package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Button
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.ButtonTapped
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.ResetUnavailableReason
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.ScreenOpened
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Screen
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.SaveResult
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.Trigger
import com.tangem.sdk.api.analytics.CardSdkScreensAnalyticsEvent.CardSettings
import com.tangem.sdk.api.analytics.CardSdkScreensAnalyticsEvent.ExistingWallet
import com.tangem.sdk.api.analytics.CardSdkScreensAnalyticsEvent.Onboarding
import com.tangem.sdk.passwordmanager.AccessCodeSaveResult
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CardSdkAnalyticsSender @Inject constructor(
    private val analyticsEventHandler: AnalyticsEventHandler,
    private val analyticsSession: CardSdkAnalyticsSession,
) {

    fun send(event: CardSdkAnalyticsEvent) {
        analyticsSession.onEvent(event)
        val source = analyticsSession.source
        listOfNotNull(
            onboardingEvent(event),
            existingWalletEvent(event),
            accessCodeEvent(event, source),
            accessCodeRecoveryEvent(event, source),
            cardSettingsEvent(event),
        ).forEach(analyticsEventHandler::send)
    }

    private fun onboardingEvent(event: CardSdkAnalyticsEvent): AnalyticsEvent? =
        if (event.isScreenOpened(Screen.AlreadyActivated)) Onboarding.ExistingWalletStarted() else null

    private fun existingWalletEvent(event: CardSdkAnalyticsEvent): AnalyticsEvent? = when {
        event.isScreenOpened(Screen.AlreadyActivated) -> ExistingWallet.AlreadyActivatedScreenOpened()
        event is ButtonTapped && event.screen == Screen.AlreadyActivated -> when (event.button) {
            Button.ActivatedEarlier -> ExistingWallet.ButtonActivatedEarlier()
            Button.NewWallet -> ExistingWallet.ButtonNewWallet()
            Button.Close -> ExistingWallet.ButtonClose()
            else -> null
        }
        else -> null
    }

    private fun accessCodeEvent(event: CardSdkAnalyticsEvent, source: ScreensSources?): AnalyticsEvent? = when (event) {
        is ScreenOpened -> if (event.screen == Screen.EnterAccessCode) {
            AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source)
        } else {
            null
        }
        is ButtonTapped -> when {
            event.button == Button.ForgotCode -> AccessCodeAnalyticsEvent.ButtonForgotCode(source)
            event.button == Button.Close && event.screen == Screen.EnterAccessCode -> {
                AccessCodeAnalyticsEvent.ButtonBack(source)
            }
            else -> null
        }
        is CardSdkAnalyticsEvent.AccessCodeSubmitted -> {
            AccessCodeAnalyticsEvent.ButtonContinue(source, event.inputMethod.toInputMethod())
        }
        is CardSdkAnalyticsEvent.AccessCodeRejected -> AccessCodeAnalyticsEvent.WrongAccessCode(source, event.attempt)
        is CardSdkAnalyticsEvent.AccessCodeAccepted -> {
            AccessCodeAnalyticsEvent.AccessCodeVerified(source, event.attempt, event.inputMethod.toInputMethod())
        }
        is CardSdkAnalyticsEvent.SavePasswordRequested -> savePasswordRequested(event)
        else -> null
    }

    private fun accessCodeRecoveryEvent(event: CardSdkAnalyticsEvent, source: ScreensSources?): AnalyticsEvent? =
        when (event) {
            CardSdkAnalyticsEvent.ResetCodesStarted -> AccessCodeRecoveryAnalyticsEvent.FlowStarted(source)
            is ScreenOpened -> accessCodeRecoveryScreenOpened(event.screen)
            is ButtonTapped -> when {
                event.button == Button.Continue && event.screen == Screen.ResetCodesIntro -> {
                    AccessCodeRecoveryAnalyticsEvent.IntroButtonContinue()
                }
                event.button == Button.Finish && event.screen == Screen.ResetCodesCodeChanged -> {
                    AccessCodeRecoveryAnalyticsEvent.ButtonFinish()
                }
                else -> null
            }
            is CardSdkAnalyticsEvent.ResetCodesScanFailed -> event.screen.toScanStep()?.let { step ->
                AccessCodeRecoveryAnalyticsEvent.ScanError(step, event.errorCode)
            }
            is CardSdkAnalyticsEvent.ResetCodesCanceled -> {
                event.screen.toFlowStep()?.let(AccessCodeRecoveryAnalyticsEvent::FlowCanceled)
            }
            is CardSdkAnalyticsEvent.ResetCodesUnavailable -> {
                AccessCodeRecoveryAnalyticsEvent.RestoreUnavailable(event.reason.toReason())
            }
            else -> null
        }

    private fun accessCodeRecoveryScreenOpened(screen: Screen): AnalyticsEvent? = when (screen) {
        Screen.ResetCodesIntro -> AccessCodeRecoveryAnalyticsEvent.IntroScreenOpened()
        Screen.ResetCodesNewCode -> AccessCodeRecoveryAnalyticsEvent.NewCodeScreenOpened()
        Screen.ResetCodesCodeChanged -> AccessCodeRecoveryAnalyticsEvent.CodeChangedScreenOpened()
        else -> screen.toScanStep()?.let(AccessCodeRecoveryAnalyticsEvent::ScanScreenOpened)
    }

    private fun cardSettingsEvent(event: CardSdkAnalyticsEvent): AnalyticsEvent? =
        if (event.isScreenOpened(Screen.ChangeAccessCodeNewCode)) CardSettings.NewAccessCodeScreenOpened() else null

    private fun savePasswordRequested(event: CardSdkAnalyticsEvent.SavePasswordRequested): AnalyticsEvent? {
        val result = when (event.result) {
            AccessCodeSaveResult.Saved -> SaveResult.Saved
            AccessCodeSaveResult.Dismissed -> SaveResult.Dismissed
            AccessCodeSaveResult.NotShown -> return null
        }
        val trigger = when (event.trigger) {
            CardSdkAnalyticsEvent.SavePasswordTrigger.Change -> Trigger.Change
            CardSdkAnalyticsEvent.SavePasswordTrigger.Recovery -> Trigger.Recovery
        }
        return AccessCodeAnalyticsEvent.SavePasswordRequested(trigger, result)
    }

    private fun CardSdkAnalyticsEvent.InputMethod.toInputMethod(): AccessCodeAnalyticsEvent.InputMethod = when (this) {
        CardSdkAnalyticsEvent.InputMethod.Typed -> AccessCodeAnalyticsEvent.InputMethod.Typed
        CardSdkAnalyticsEvent.InputMethod.Autofill -> AccessCodeAnalyticsEvent.InputMethod.Autofill
    }

    private fun ResetUnavailableReason.toReason(): AccessCodeRecoveryAnalyticsEvent.Reason = when (this) {
        ResetUnavailableReason.NoBackup -> AccessCodeRecoveryAnalyticsEvent.Reason.NoBackup
        ResetUnavailableReason.RecoveryDisabled -> AccessCodeRecoveryAnalyticsEvent.Reason.RecoveryDisabled
    }

    private fun Screen.toScanStep(): AccessCodeRecoveryAnalyticsEvent.ScanStep? = when (this) {
        Screen.ResetCodesScanTarget -> AccessCodeRecoveryAnalyticsEvent.ScanStep.Target
        Screen.ResetCodesScanBackup -> AccessCodeRecoveryAnalyticsEvent.ScanStep.Backup
        Screen.ResetCodesScanTargetAgain -> AccessCodeRecoveryAnalyticsEvent.ScanStep.TargetAgain
        else -> null
    }

    private fun Screen.toFlowStep(): AccessCodeRecoveryAnalyticsEvent.FlowStep? = when (this) {
        Screen.ResetCodesIntro -> AccessCodeRecoveryAnalyticsEvent.FlowStep.Intro
        Screen.ResetCodesNewCode -> AccessCodeRecoveryAnalyticsEvent.FlowStep.NewCode
        Screen.ResetCodesScanTarget -> AccessCodeRecoveryAnalyticsEvent.FlowStep.Target
        Screen.ResetCodesScanBackup -> AccessCodeRecoveryAnalyticsEvent.FlowStep.Backup
        Screen.ResetCodesScanTargetAgain -> AccessCodeRecoveryAnalyticsEvent.FlowStep.TargetAgain
        else -> null
    }

    private fun CardSdkAnalyticsEvent.isScreenOpened(screen: Screen): Boolean =
        this is ScreenOpened && this.screen == screen
}