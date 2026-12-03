package com.tangem.features.welcome.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam

/** Sign In events that screens outside the welcome feature send. */
interface ExternalSignInAnalyticsEvents {

    fun buttonAddWallet(source: AnalyticsParam.ScreensSources): AnalyticsEvent

    fun buttonBiometricSignIn(): AnalyticsEvent
}