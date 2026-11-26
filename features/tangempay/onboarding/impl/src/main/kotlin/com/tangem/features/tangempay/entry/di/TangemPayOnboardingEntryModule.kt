package com.tangem.features.tangempay.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry
import com.tangem.features.tangempay.entry.DefaultTangemPayOnboardingComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface TangemPayOnboardingEntryModule {

    @Binds
    @IntoMap
    @ClassKey(TangemPayOnboardingFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultTangemPayOnboardingComponentFactory): FeatureComponentFactory<*>
}