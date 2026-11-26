package com.tangem.features.send.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.send.api.SendFeatureEntry
import com.tangem.features.send.entry.DefaultSendComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface SendEntryModule {

    @Binds
    @IntoMap
    @ClassKey(SendFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultSendComponentFactory): FeatureComponentFactory<*>
}