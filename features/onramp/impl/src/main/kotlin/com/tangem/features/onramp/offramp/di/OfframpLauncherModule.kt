package com.tangem.features.onramp.offramp.di

import com.tangem.features.onramp.OfframpLauncher
import com.tangem.features.onramp.offramp.DefaultOfframpLauncher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface OfframpLauncherModule {

    @Binds
    fun bindOfframpLauncher(impl: DefaultOfframpLauncher): OfframpLauncher
}