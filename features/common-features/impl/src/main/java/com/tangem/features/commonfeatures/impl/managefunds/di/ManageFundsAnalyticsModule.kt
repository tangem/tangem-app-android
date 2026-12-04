package com.tangem.features.commonfeatures.impl.managefunds.di

import com.tangem.features.commonfeatures.api.managefunds.ExternalManageFundsAnalyticsEvents
import com.tangem.features.commonfeatures.impl.managefunds.analytics.DefaultExternalManageFundsAnalyticsEvents
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface ManageFundsAnalyticsModule {

    @Binds
    fun bindExternalManageFundsAnalyticsEvents(
        impl: DefaultExternalManageFundsAnalyticsEvents,
    ): ExternalManageFundsAnalyticsEvents
}