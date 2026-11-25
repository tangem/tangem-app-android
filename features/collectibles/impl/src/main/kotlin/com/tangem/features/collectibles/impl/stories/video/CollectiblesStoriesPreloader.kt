package com.tangem.features.collectibles.impl.stories.video

import com.tangem.core.media.RemoteClipCache
import com.tangem.utils.coroutines.AppCoroutineScope
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads the story's clips ahead of the story, on the application scope, so a screen closed meanwhile still leaves
 * them on disk. A clip already there is skipped, and a failed one is tried again by the next call.
 */
@Deprecated(
    message = "A stopgap for the Packs story. It moves to stories-v2 and its StoriesV2Prefetcher once the stories " +
        "contract has per-slide actions, next/close targets and a hold end behaviour.",
)
@Singleton
internal class CollectiblesStoriesPreloader @Inject constructor(
    @CollectiblesStoriesClip private val cache: RemoteClipCache,
    private val appScope: AppCoroutineScope,
    private val dispatchers: CoroutineDispatcherProvider,
) {

    private var job: Job? = null

    fun isReady(): Boolean = CollectiblesStoriesVideos.urls.all(cache::isFullyCached)

    fun preload() {
        if (job?.isActive == true) return

        job = appScope.launch(dispatchers.io) {
            CollectiblesStoriesVideos.urls.forEach { url -> download(url) }
        }
    }

    private suspend fun download(url: String) {
        if (cache.isFullyCached(url)) return

        runSuspendCatching { cache.download(url) }
            .onFailure { error -> TangemLogger.e("Collectibles stories: failed to preload $url", error) }
    }
}