package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam.ScreensSources
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Button
import com.tangem.sdk.analytics.CardSdkAnalyticsEvent.Screen
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.SaveResult
import com.tangem.sdk.api.analytics.AccessCodeAnalyticsEvent.SavePasswordRequested.Trigger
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
        toAnalyticsEvents(event, analyticsSession.source).forEach(analyticsEventHandler::send)
    }

    private fun toAnalyticsEvents(event: CardSdkAnalyticsEvent, source: ScreensSources?): List<AnalyticsEvent> =
        when (event) {
            is CardSdkAnalyticsEvent.ScreenOpened -> screenOpened(event.screen, source)
            is CardSdkAnalyticsEvent.ButtonTapped -> listOfNotNull(buttonTapped(event.button, event.screen, source))
            is CardSdkAnalyticsEvent.AccessCodeSubmitted -> listOf(
                AccessCodeAnalyticsEvent.ButtonContinue(source, event.inputMethod.toInputMethod()),
            )
            is CardSdkAnalyticsEvent.AccessCodeRejected -> listOf(
                AccessCodeAnalyticsEvent.WrongAccessCode(source, event.attempt),
            )
            is CardSdkAnalyticsEvent.AccessCodeAccepted -> listOf(
                AccessCodeAnalyticsEvent.AccessCodeVerified(source, event.attempt, event.inputMethod.toInputMethod()),
            )
            CardSdkAnalyticsEvent.ResetCodesStarted -> listOf(AccessCodeRecoveryAnalyticsEvent.FlowStarted(source))
            is CardSdkAnalyticsEvent.SavePasswordRequested -> listOfNotNull(savePasswordRequested(event))
        }

    private fun screenOpened(screen: Screen, source: ScreensSources?): List<AnalyticsEvent> = when (screen) {
        Screen.EnterAccessCode -> listOf(AccessCodeAnalyticsEvent.EnterAccessCodeScreenOpened(source))
        Screen.AlreadyActivated -> listOf(
            CardSdkScreensAnalyticsEvent.ExistingWalletOnboardingStarted(),
            CardSdkScreensAnalyticsEvent.AlreadyActivatedScreenOpened(),
        )
        Screen.ChangeAccessCodeNewCode -> listOf(CardSdkScreensAnalyticsEvent.NewAccessCodeScreenOpened())
        Screen.ResetCodesIntro -> listOf(AccessCodeRecoveryAnalyticsEvent.IntroScreenOpened())
        Screen.ResetCodesNewCode -> listOf(AccessCodeRecoveryAnalyticsEvent.NewCodeScreenOpened())
    }

    private fun buttonTapped(button: Button, screen: Screen, source: ScreensSources?): AnalyticsEvent? = when (button) {
        Button.ForgotCode -> AccessCodeAnalyticsEvent.ButtonForgotCode(source)
        Button.ActivatedEarlier -> CardSdkScreensAnalyticsEvent.ButtonActivatedEarlier()
        Button.NewWallet -> CardSdkScreensAnalyticsEvent.ButtonNewWallet()
        Button.Close -> when (screen) {
            Screen.EnterAccessCode -> AccessCodeAnalyticsEvent.ButtonBack(source)
            Screen.AlreadyActivated -> CardSdkScreensAnalyticsEvent.ButtonCloseAlreadyActivated()
            else -> null
        }
        Button.Continue -> if (screen == Screen.ResetCodesIntro) {
            AccessCodeRecoveryAnalyticsEvent.IntroButtonContinue()
        } else {
            null
        }
    }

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
}