package com.tangem.features.polymarket.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.impl.entry.DefaultPolymarketComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface PolymarketEntryModule {

    @Binds
    @IntoMap
    @ClassKey(PolymarketFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultPolymarketComponentFactory): FeatureComponentFactory<*>
}