package com.tangem.features.allservices.impl.deeplink.di

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkKey
import com.tangem.features.allservices.impl.deeplink.AllServicesDeepLinkHandler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface AllServicesDeepLinkModule {

    @Binds
    @IntoMap
    @DeepLinkKey(AllServicesDeepLinkHandler.DEEPLINK_KEY)
    fun bindAllServicesDeepLinkHandler(impl: AllServicesDeepLinkHandler): DeepLinkHandler
}