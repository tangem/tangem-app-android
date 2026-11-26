package com.tangem.features.tangempay.eligibility.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.features.tangempay.eligibility.entry.DefaultTangemPayEligibilityComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface TangemPayEligibilityEntryModule {

    @Binds
    @IntoMap
    @ClassKey(TangemPayEligibilityFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultTangemPayEligibilityComponentFactory): FeatureComponentFactory<*>
}