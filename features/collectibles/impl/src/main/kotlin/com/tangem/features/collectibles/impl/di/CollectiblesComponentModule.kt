package com.tangem.features.collectibles.impl.di

import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.core.navigation.deeplink.DeepLinkKey
import com.tangem.features.collectibles.api.CollectiblesEntryComponent
import com.tangem.features.collectibles.impl.DefaultCollectiblesEntryComponent
import com.tangem.features.collectibles.impl.deeplink.CollectiblesDeepLinkHandler
import com.tangem.features.collectibles.impl.discovery.CollectiblesDiscoveryComponent
import com.tangem.features.collectibles.impl.discovery.DefaultCollectiblesDiscoveryComponent
import com.tangem.features.collectibles.impl.packopening.video.DefaultPackRevealVideoPlayerFactory
import com.tangem.features.collectibles.impl.packopening.video.PackRevealVideoPlayer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoMap
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal interface CollectiblesComponentModule {

    @Binds
    @Singleton
    fun bindCollectiblesEntryComponentFactory(
        impl: DefaultCollectiblesEntryComponent.Factory,
    ): CollectiblesEntryComponent.Factory

    @Binds
    @Singleton
    fun bindCollectiblesDiscoveryComponentFactory(
        impl: DefaultCollectiblesDiscoveryComponent.Factory,
    ): CollectiblesDiscoveryComponent.Factory

    @Binds
    @Singleton
    fun bindPackRevealVideoPlayerFactory(impl: DefaultPackRevealVideoPlayerFactory): PackRevealVideoPlayer.Factory

    @Binds
    @IntoMap
    @DeepLinkKey(CollectiblesDeepLinkHandler.DEEPLINK_KEY)
    fun bindCollectiblesDeepLinkHandler(impl: CollectiblesDeepLinkHandler): DeepLinkHandler
}