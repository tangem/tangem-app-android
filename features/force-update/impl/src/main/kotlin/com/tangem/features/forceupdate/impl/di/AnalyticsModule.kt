package com.tangem.features.forceupdate.impl.di

import com.tangem.features.forceupdate.ExternalForceUpdateAnalyticsEvents
import com.tangem.features.forceupdate.impl.analytics.DefaultExternalForceUpdateAnalyticsEvents
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface AnalyticsModule {

    @Binds
    fun bindExternalForceUpdateAnalyticsEvents(
        impl: DefaultExternalForceUpdateAnalyticsEvents,
    ): ExternalForceUpdateAnalyticsEvents
}