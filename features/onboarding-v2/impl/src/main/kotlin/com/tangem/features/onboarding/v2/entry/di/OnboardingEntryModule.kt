package com.tangem.features.onboarding.v2.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.onboarding.v2.entry.DefaultOnboardingComponentFactory
import com.tangem.features.onboarding.v2.entry.OnboardingFeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface OnboardingEntryModule {

    @Binds
    @IntoMap
    @ClassKey(OnboardingFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultOnboardingComponentFactory): FeatureComponentFactory<*>
}