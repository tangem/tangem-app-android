package com.tangem.features.earn.impl.di

import com.tangem.features.earn.impl.picker.DefaultEarnHeroPosters
import com.tangem.features.earn.impl.picker.EarnHeroPosters
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface EarnHeroPostersModule {

    @Binds
    fun bindHeroPosters(posters: DefaultEarnHeroPosters): EarnHeroPosters
}