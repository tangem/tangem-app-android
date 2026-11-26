package com.tangem.features.welcome.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.welcome.WelcomeFeatureEntry
import com.tangem.features.welcome.impl.entry.DefaultWelcomeComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface WelcomeEntryModule {

    @Binds
    @IntoMap
    @ClassKey(WelcomeFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultWelcomeComponentFactory): FeatureComponentFactory<*>
}