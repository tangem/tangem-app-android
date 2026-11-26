package com.tangem.features.onramp.entry.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import com.tangem.features.onramp.OnrampFeatureEntry
import com.tangem.features.onramp.entry.DefaultOnrampComponentFactory
import com.tangem.features.onramp.entry.OnrampInnerComponentFactory
import com.tangem.features.onramp.entry.OnrampInnerRoute
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ClassKey
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface OnrampEntryModule {

    @Binds
    @IntoMap
    @ClassKey(OnrampFeatureEntry::class)
    fun bindEntryFactory(factory: DefaultOnrampComponentFactory): FeatureComponentFactory<*>

    @Binds
    @IntoMap
    @ClassKey(OnrampInnerRoute::class)
    fun bindInnerRouteFactory(factory: OnrampInnerComponentFactory): FeatureComponentFactory<*>
}