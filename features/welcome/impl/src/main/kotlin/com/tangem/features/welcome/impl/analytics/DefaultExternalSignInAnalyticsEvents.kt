package com.tangem.features.welcome.impl.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.features.welcome.analytics.ExternalSignInAnalyticsEvents
import javax.inject.Inject

internal class DefaultExternalSignInAnalyticsEvents @Inject constructor() : ExternalSignInAnalyticsEvents {

    override fun buttonAddWallet(source: AnalyticsParam.ScreensSources): AnalyticsEvent =
        SignInAnalyticsEvent.ButtonAddWallet(source)

    override fun buttonBiometricSignIn(): AnalyticsEvent = SignInAnalyticsEvent.ButtonBiometricSignIn()
}