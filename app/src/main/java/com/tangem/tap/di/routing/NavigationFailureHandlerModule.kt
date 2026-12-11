package com.tangem.tap.di.routing

import com.tangem.core.navigation.impl.router.NavigationFailureHandler
import com.tangem.tap.routing.DefaultNavigationFailureHandler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface NavigationFailureHandlerModule {

    @Binds
    fun bindNavigationFailureHandler(impl: DefaultNavigationFailureHandler): NavigationFailureHandler
}