package com.tangem.features.tangempay.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.tangempay.components.TangemPayDetailsFeatureEntry
import com.tangem.features.tangempay.entry.DefaultTangemPayDetailsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface TangemPayDetailsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(TangemPayDetailsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultTangemPayDetailsComponentFactory): FeatureComponentFactory<*>
}