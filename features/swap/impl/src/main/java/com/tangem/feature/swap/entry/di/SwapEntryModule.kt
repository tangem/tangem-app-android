package com.tangem.feature.swap.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.swap.entry.DefaultSwapComponentFactory
import com.tangem.features.swap.SwapFeatureEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface SwapEntryModule {

    @Binds
    @IntoMap
    @ClassKey(SwapFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultSwapComponentFactory): FeatureComponentFactory<*>
}