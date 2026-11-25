package com.tangem.features.collectibles.impl.stories.video

import android.content.Context
import com.tangem.core.media.DiskRemoteClipCache
import com.tangem.core.media.RemoteClipCache
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
internal annotation class CollectiblesStoriesClip

@Module
@InstallIn(SingletonComponent::class)
internal object CollectiblesStoriesClipModule {

    private const val CACHE_DIR_NAME = "collectibles-stories"
    private const val CACHE_MAX_BYTES = 32L * 1024L * 1024L

    @Provides
    @Singleton
    @CollectiblesStoriesClip
    fun provideStoriesClipCache(
        @ApplicationContext context: Context,
        dispatchers: CoroutineDispatcherProvider,
    ): RemoteClipCache = DiskRemoteClipCache(
        context = context,
        dispatchers = dispatchers,
        dirName = CACHE_DIR_NAME,
        maxBytes = CACHE_MAX_BYTES,
    )
}

@Module
@InstallIn(SingletonComponent::class)
internal interface CollectiblesStoryVideoPlayerModule {

    @Suppress("DEPRECATION")
    @Binds
    fun bindVideoPlayerFactory(impl: DefaultCollectiblesStoryVideoPlayerFactory): CollectiblesStoryVideoPlayer.Factory
}