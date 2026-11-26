package com.tangem.features.onboarding.v2.entry

import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.decompose.FeatureComponentFactory
import javax.inject.Inject

internal class DefaultOnboardingComponentFactory @Inject constructor(
    private val onboardingEntryComponentFactory: OnboardingEntryComponent.Factory,
) : FeatureComponentFactory<OnboardingFeatureEntry> {

    override fun create(context: AppComponentContext, entry: OnboardingFeatureEntry): ComposableContentComponent {
        return onboardingEntryComponentFactory.create(
            context = context,
            params = OnboardingEntryComponent.Params(
                scanResponse = entry.scanResponse,
                mode = when (val mode = entry.mode) {
                    is OnboardingFeatureEntry.Mode.Onboarding ->
                        OnboardingEntryComponent.Mode.Onboarding
                    is OnboardingFeatureEntry.Mode.AddBackupWallet1 ->
                        OnboardingEntryComponent.Mode.AddBackupWallet1
                    is OnboardingFeatureEntry.Mode.WelcomeOnlyTwin ->
                        OnboardingEntryComponent.Mode.WelcomeOnlyTwin
                    is OnboardingFeatureEntry.Mode.RecreateWalletTwin ->
                        OnboardingEntryComponent.Mode.RecreateWalletTwin
                    is OnboardingFeatureEntry.Mode.ContinueFinalize ->
                        OnboardingEntryComponent.Mode.ContinueFinalize
                    is OnboardingFeatureEntry.Mode.UpgradeHotWallet ->
                        OnboardingEntryComponent.Mode.UpgradeHotWallet(mode.userWalletId)
                    is OnboardingFeatureEntry.Mode.AddressSync ->
                        OnboardingEntryComponent.Mode.AddressSync(
                            mode.userWalletId,
                            mode.isWalletStarted,
                        )
                },
            ),
        )
    }
}