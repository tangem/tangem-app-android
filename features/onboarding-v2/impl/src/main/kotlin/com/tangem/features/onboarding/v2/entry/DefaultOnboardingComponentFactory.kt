package com.tangem.features.onboarding.v2.entry

import com.tangem.common.routing.AppRoute
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import javax.inject.Inject

internal class DefaultOnboardingComponentFactory @Inject constructor(
    private val onboardingEntryComponentFactory: OnboardingEntryComponent.Factory,
) : FeatureComponentFactory<OnboardingEntry> {

    override fun create(context: AppComponentContext, entry: OnboardingEntry): ComposableContentComponent {
        return onboardingEntryComponentFactory.create(
            context = context,
            params = OnboardingEntryComponent.Params(
                scanResponse = entry.scanResponse,
                mode = when (val mode = entry.mode) {
                    is AppRoute.Onboarding.Mode.Onboarding ->
                        OnboardingEntryComponent.Mode.Onboarding
                    is AppRoute.Onboarding.Mode.AddBackupWallet1 ->
                        OnboardingEntryComponent.Mode.AddBackupWallet1
                    is AppRoute.Onboarding.Mode.WelcomeOnlyTwin ->
                        OnboardingEntryComponent.Mode.WelcomeOnlyTwin
                    is AppRoute.Onboarding.Mode.RecreateWalletTwin ->
                        OnboardingEntryComponent.Mode.RecreateWalletTwin
                    is AppRoute.Onboarding.Mode.ContinueFinalize ->
                        OnboardingEntryComponent.Mode.ContinueFinalize
                    is AppRoute.Onboarding.Mode.UpgradeHotWallet ->
                        OnboardingEntryComponent.Mode.UpgradeHotWallet(mode.userWalletId)
                    is AppRoute.Onboarding.Mode.AddressSync ->
                        OnboardingEntryComponent.Mode.AddressSync(
                            mode.userWalletId,
                            mode.isWalletStarted,
                        )
                },
            ),
        )
    }
}