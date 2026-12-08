package com.tangem.features.welcome.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.CriticalEvent
import com.tangem.core.analytics.models.MobileContextExcluded
import com.tangem.core.analytics.models.TrackingContextExcludedEvent

internal sealed class SignInAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = "Sign In", event = event, params = params) {

    /** Tracks the user landing on the app's sign-in screen when a saved card exists. */
    class ScreenOpened(walletsCount: Int) : SignInAnalyticsEvent(
        event = "Sign In Screen Opened",
        params = mapOf(AnalyticsParam.WALLETS_COUNT to walletsCount.toString()),
    ), CriticalEvent, TrackingContextExcludedEvent

    class ButtonBiometricSignIn : SignInAnalyticsEvent(event = "Button - Biometric Sign In")

    class ButtonUnlockAllWithBiometric :
        SignInAnalyticsEvent(event = "Button - Unlock All With Biometric"),
        MobileContextExcluded

    data class ErrorBiometricUpdated(
        val isFromUnlockAll: Boolean,
    ) : SignInAnalyticsEvent(event = "Error - Biometric Updated"), TrackingContextExcludedEvent {

        override val isTrackingContextExcluded: Boolean
            get() = isFromUnlockAll
    }

    class ButtonWallet(
        signInType: AnalyticsParam.SignInType,
        walletsCount: Int,
    ) : SignInAnalyticsEvent(
        event = "Button - Wallet",
        params = buildMap {
            put(AnalyticsParam.WALLETS_COUNT, walletsCount.toString())
            put(AnalyticsParam.SIGN_IN_TYPE, signInType.value)
        },
    )

    class ButtonAddWallet(
        source: AnalyticsParam.ScreensSources,
    ) : SignInAnalyticsEvent(
        event = "Button - Add Wallet",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    ), TrackingContextExcludedEvent
}