package com.tangem.features.walletconnect.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.walletconnect.components.WalletConnectFeatureEntry
import com.tangem.features.walletconnect.entry.DefaultWalletConnectComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface WalletConnectEntryModule {

    @Binds
    @IntoMap
    @ClassKey(WalletConnectFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultWalletConnectComponentFactory): FeatureComponentFactory<*>
}