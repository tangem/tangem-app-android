package com.tangem.features.allservices.impl.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.allservices.api.AllServicesFeatureEntry
import com.tangem.features.allservices.api.AllServicesIntroFeatureEntry
import com.tangem.features.allservices.impl.entry.DefaultAllServicesComponentFactory
import com.tangem.features.allservices.impl.entry.DefaultAllServicesIntroComponentFactory
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AllServicesEntryModule {

    @Binds
    @IntoMap
    @ClassKey(AllServicesFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultAllServicesComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(AllServicesIntroFeatureEntry::class)
    fun bindIntroEntryFactory(factory: DefaultAllServicesIntroComponentFactory): FeatureComponentFactory<*>
}