package com.tangem.features.createwalletstart.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.createwalletstart.CreateWalletStartFeatureEntry
import com.tangem.features.createwalletstart.entry.DefaultCreateWalletStartComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface CreateWalletStartEntryModule {

    @Binds
    @IntoMap
    @ClassKey(CreateWalletStartFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultCreateWalletStartComponentFactory): FeatureComponentFactory<*>
}