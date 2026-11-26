package com.tangem.features.yield.supply.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.yield.supply.api.YieldSupplyFeatureEntry
import com.tangem.features.yield.supply.impl.entry.DefaultYieldSupplyComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface YieldSupplyEntryFactoryModule {

    @Binds
    @IntoMap
    @ClassKey(YieldSupplyFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultYieldSupplyComponentFactory): FeatureComponentFactory<*>
}