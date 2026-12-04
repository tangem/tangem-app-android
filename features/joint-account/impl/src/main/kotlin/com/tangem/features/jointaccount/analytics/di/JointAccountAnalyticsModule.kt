package com.tangem.features.jointaccount.analytics.di

import com.tangem.features.jointaccount.analytics.DefaultExternalJointAccountAnalyticsEvents
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface JointAccountAnalyticsModule {

    @Binds
    fun bindExternalJointAccountAnalyticsEvents(
        impl: DefaultExternalJointAccountAnalyticsEvents,
    ): ExternalJointAccountAnalyticsEvents
}