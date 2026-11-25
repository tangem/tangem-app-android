package com.tangem.feature.wallet.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.wallet.entry.DefaultWalletComponentFactory
import com.tangem.features.wallet.WalletEntry
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface WalletEntryModule {

    @Binds
    @IntoMap
    @ClassKey(WalletEntry::class)
    fun bindEntryFactory(factory: DefaultWalletComponentFactory): FeatureComponentFactory<*>
}