package com.tangem.features.earn.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.earn.api.EarnFeatureEntry
import com.tangem.features.earn.impl.entry.DefaultEarnComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface EarnEntryModule {

    @Binds
    @IntoMap
    @ClassKey(EarnFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultEarnComponentFactory): FeatureComponentFactory<*>
}