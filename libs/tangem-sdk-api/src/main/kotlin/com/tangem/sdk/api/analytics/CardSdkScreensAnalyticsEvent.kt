package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.CriticalEvent

sealed class CardSdkScreensAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = category, event = event, params = params) {

    class ExistingWalletOnboardingStarted : CardSdkScreensAnalyticsEvent(
        category = ONBOARDING,
        event = "Onboarding Started",
        params = mapOf(AnalyticsParam.SOURCE to AnalyticsParam.ScreensSources.ExistingWallet.value),
    ), CriticalEvent

    class AlreadyActivatedScreenOpened : CardSdkScreensAnalyticsEvent(
        category = EXISTING_WALLET,
        event = "Already Activated Screen Opened",
    )

    class ButtonActivatedEarlier : CardSdkScreensAnalyticsEvent(
        category = EXISTING_WALLET,
        event = "Button - Activated Earlier",
    )

    class ButtonNewWallet : CardSdkScreensAnalyticsEvent(category = EXISTING_WALLET, event = "Button - New Wallet")

    class ButtonCloseAlreadyActivated : CardSdkScreensAnalyticsEvent(
        category = EXISTING_WALLET,
        event = "Button - Close",
    )

    class NewAccessCodeScreenOpened : CardSdkScreensAnalyticsEvent(
        category = "Settings / Card Settings",
        event = "New Access Code Screen Opened",
    )
}

private const val ONBOARDING = "Onboarding"
private const val EXISTING_WALLET = "Onboarding / Existing Wallet"