package com.tangem.features.hotwallet

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.factory.ComponentFactory
import com.tangem.core.ui.decompose.ComposableContentComponent

interface AddExistingWalletComponent : ComposableContentComponent {

    data class Params(
        val mode: HotWalletFeatureEntry.AddExistingWallet.Mode =
            HotWalletFeatureEntry.AddExistingWallet.Mode.RecoveryPhrase,
        /** `false` when the screen that led here has already reported the onboarding start. */
        val shouldSendOnboardingStarted: Boolean = false,
        /** Reported with the onboarding finish and the created wallet */
        val analyticsSource: AnalyticsParam.ScreensSources = AnalyticsParam.ScreensSources.ImportWallet,
    )

    interface Factory : ComponentFactory<Params, AddExistingWalletComponent>
}