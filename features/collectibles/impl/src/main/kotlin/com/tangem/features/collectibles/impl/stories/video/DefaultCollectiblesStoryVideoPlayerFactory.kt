package com.tangem.features.collectibles.impl.stories.video

import android.content.Context
import com.tangem.core.media.RemoteClipCache
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

@Deprecated(
    message = "A stopgap for the Packs story. It goes away with CollectiblesStoryVideoPlayer once the story moves to " +
        "stories-v2.",
)
@Suppress("DEPRECATION")
internal class DefaultCollectiblesStoryVideoPlayerFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    @CollectiblesStoriesClip private val cache: RemoteClipCache,
) : CollectiblesStoryVideoPlayer.Factory {

    override fun create(urls: List<String>): CollectiblesStoryVideoPlayer {
        return DefaultCollectiblesStoryVideoPlayer(context = context, cache = cache, urls = urls)
    }
}