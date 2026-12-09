package com.tangem.features.collectibles.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.collectibles.api.CollectiblesChooseWalletFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.impl.entry.DefaultCollectiblesChooseWalletComponentFactory
import com.tangem.features.collectibles.impl.entry.DefaultCollectiblesComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface CollectiblesEntryModule {

    @Binds
    @IntoMap
    @ClassKey(CollectiblesFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultCollectiblesComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(CollectiblesChooseWalletFeatureEntry::class)
    fun bindChooseWalletEntryFactory(
        factory: DefaultCollectiblesChooseWalletComponentFactory,
    ): FeatureComponentFactory<*>
}