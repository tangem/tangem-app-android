package com.tangem.store.features.appsettings.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.store.features.appsettings.api.AppSettingsFeatureEntry
import com.tangem.store.features.appsettings.impl.entry.DefaultAppSettingsComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AppSettingsEntryModule {

    @Binds
    @IntoMap
    @ClassKey(AppSettingsFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultAppSettingsComponentFactory): FeatureComponentFactory<*>
}