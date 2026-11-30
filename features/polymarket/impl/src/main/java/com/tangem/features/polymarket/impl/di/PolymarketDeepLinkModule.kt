package com.tangem.features.polymarket.impl.di

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkKey
import com.tangem.features.polymarket.impl.deeplink.PredictionsDeepLinkHandler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap

@Module
@InstallIn(SingletonComponent::class)
internal interface PolymarketDeepLinkModule {

    @Binds
    @IntoMap
    @DeepLinkKey(PredictionsDeepLinkHandler.DEEPLINK_KEY)
    fun bindPredictionsDeepLinkHandler(impl: PredictionsDeepLinkHandler): DeepLinkHandler
}