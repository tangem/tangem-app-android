package com.tangem.features.feed.earn.di

import com.tangem.features.feed.earn.EarnTypeComponent
import com.tangem.features.feed.earn.earntype.DefaultEarnTypeComponent
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface EarnTypeModule {

    @Binds
    fun bindEarnTypeComponentFactory(factory: DefaultEarnTypeComponent.Factory): EarnTypeComponent.Factory
}