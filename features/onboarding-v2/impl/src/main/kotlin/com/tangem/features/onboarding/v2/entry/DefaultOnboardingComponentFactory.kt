package com.tangem.features.onboarding.v2.entry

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
                    is OnboardingEntry.Mode.Onboarding ->
                        OnboardingEntryComponent.Mode.Onboarding
                    is OnboardingEntry.Mode.AddBackupWallet1 ->
                        OnboardingEntryComponent.Mode.AddBackupWallet1
                    is OnboardingEntry.Mode.WelcomeOnlyTwin ->
                        OnboardingEntryComponent.Mode.WelcomeOnlyTwin
                    is OnboardingEntry.Mode.RecreateWalletTwin ->
                        OnboardingEntryComponent.Mode.RecreateWalletTwin
                    is OnboardingEntry.Mode.ContinueFinalize ->
                        OnboardingEntryComponent.Mode.ContinueFinalize
                    is OnboardingEntry.Mode.UpgradeHotWallet ->
                        OnboardingEntryComponent.Mode.UpgradeHotWallet(mode.userWalletId)
                    is OnboardingEntry.Mode.AddressSync ->
                        OnboardingEntryComponent.Mode.AddressSync(
                            mode.userWalletId,
                            mode.isWalletStarted,
                        )
                },
            ),
        )
    }
}