package com.tangem.features.details.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.details.component.DetailsFeatureEntry
import com.tangem.features.details.entry.DefaultDetailsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface DetailsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(DetailsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultDetailsComponentFactory): FeatureComponentFactory<*>
}