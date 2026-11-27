package com.tangem.tap.routing.di

import com.tangem.core.ui.decompose.FeatureComponentFactory
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

@Module
@InstallIn(SingletonComponent::class)
internal interface FeatureEntryModule {

    @Multibinds
    fun featureComponentFactories(): Map<Class<*>, FeatureComponentFactory<*>>
}