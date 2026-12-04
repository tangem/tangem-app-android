package com.tangem.features.onboarding.v2.design.di

import com.tangem.features.onboarding.v2.OnboardingV2FeatureToggles
import com.tangem.features.onboarding.v2.design.DefaultOnboardingDesign
import com.tangem.features.onboarding.v2.design.LegacyOnboardingDesign
import com.tangem.features.onboarding.v2.design.OnboardingDesign
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider

@Module
@InstallIn(SingletonComponent::class)
internal object OnboardingDesignModule {

    @Provides
    fun provideOnboardingDesign(
        onboardingV2FeatureToggles: OnboardingV2FeatureToggles,
        legacyDesign: Provider<LegacyOnboardingDesign>,
        defaultDesign: Provider<DefaultOnboardingDesign>,
    ): OnboardingDesign = if (onboardingV2FeatureToggles.isNewUserCodeFlowsEnabled) {
        defaultDesign.get()
    } else {
        legacyDesign.get()
    }
}