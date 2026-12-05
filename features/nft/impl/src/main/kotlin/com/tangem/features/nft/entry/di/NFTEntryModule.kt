package com.tangem.features.nft.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.nft.component.NFTFeatureEntry
import com.tangem.features.nft.entry.DefaultNFTComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface NFTEntryModule {

    @Binds
    @IntoMap
    @ClassKey(NFTFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultNFTComponentFactory): FeatureComponentFactory<*>
}