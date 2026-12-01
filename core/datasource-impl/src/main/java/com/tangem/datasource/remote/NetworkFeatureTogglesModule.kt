package com.tangem.datasource.remote

import com.tangem.core.remote.featuretoggles.NetworkFeatureToggles
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface NetworkFeatureTogglesModule {

    @Binds
    @Singleton
    fun bindNetworkFeatureToggles(impl: DefaultNetworkFeatureToggles): NetworkFeatureToggles
}