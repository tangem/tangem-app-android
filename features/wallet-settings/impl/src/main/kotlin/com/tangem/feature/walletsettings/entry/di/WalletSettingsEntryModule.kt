package com.tangem.feature.walletsettings.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.feature.walletsettings.component.WalletSettingsFeatureEntry
import com.tangem.feature.walletsettings.entry.DefaultWalletSettingsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface WalletSettingsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(WalletSettingsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultWalletSettingsComponentFactory): FeatureComponentFactory<*>
}