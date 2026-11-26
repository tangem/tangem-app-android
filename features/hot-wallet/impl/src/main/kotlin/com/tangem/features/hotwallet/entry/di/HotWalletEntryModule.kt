package com.tangem.features.hotwallet.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.hotwallet.HotWalletFeatureEntry
import com.tangem.features.hotwallet.entry.DefaultHotWalletComponentFactory
import com.tangem.features.hotwallet.entry.HotWalletInnerComponentFactory
import com.tangem.features.hotwallet.entry.HotWalletInnerRoute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface HotWalletEntryModule {

    @Binds
    @IntoMap
    @ClassKey(HotWalletFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultHotWalletComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(HotWalletInnerRoute::class)
    fun bindInnerRouteFactory(factory: HotWalletInnerComponentFactory): FeatureComponentFactory<*>
}