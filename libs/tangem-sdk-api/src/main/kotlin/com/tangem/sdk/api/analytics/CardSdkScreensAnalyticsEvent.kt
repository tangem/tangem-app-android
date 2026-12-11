package com.tangem.sdk.api.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.CriticalEvent

internal sealed class CardSdkScreensAnalyticsEvent(
    category: String,
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = category, event = event, params = params) {

    sealed class Onboarding(
        event: String,
        params: Map<String, String>,
    ) : CardSdkScreensAnalyticsEvent(category = "Onboarding", event = event, params = params) {

        class ExistingWalletStarted : Onboarding(
            event = "Onboarding Started",
            params = mapOf(AnalyticsParam.SOURCE to AnalyticsParam.ScreensSources.ExistingWallet.value),
        ), CriticalEvent
    }

    sealed class ExistingWallet(
        event: String,
    ) : CardSdkScreensAnalyticsEvent(category = "Onboarding / Existing Wallet", event = event) {

        class AlreadyActivatedScreenOpened : ExistingWallet(event = "Already Activated Screen Opened")

        class ButtonActivatedEarlier : ExistingWallet(event = "Button - Activated Earlier")

        class ButtonNewWallet : ExistingWallet(event = "Button - New Wallet")

        class ButtonClose : ExistingWallet(event = "Button - Close")
    }

    sealed class CardSettings(
        event: String,
    ) : CardSdkScreensAnalyticsEvent(category = "Settings / Card Settings", event = event) {

        class NewAccessCodeScreenOpened : CardSettings(event = "New Access Code Screen Opened")
    }
}