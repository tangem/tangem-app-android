package com.tangem.features.collectibles.impl.stories.video

import android.view.SurfaceView
import kotlinx.coroutines.flow.StateFlow

/**
 * One player and one surface for the whole story, the clips loaded as a single playlist: a slide change is a seek onto
 * an item that is already buffered, and the surface keeps the previous frame until the next one replaces it, so there
 * is no black frame between slides. Each clip pauses on its last frame; the story's progress bar decides when to move.
 */
@Deprecated(
    message = "A stopgap for the Packs story. It moves to stories-v2 and its StoryVideoPlayer once the stories " +
        "contract has per-slide actions, next/close targets and a hold end behaviour.",
)
internal interface CollectiblesStoryVideoPlayer {

    /** The clip on screen is still loading, so the progress bar waits for it. A failed clip is not waited for. */
    val isWaitingForVideo: StateFlow<Boolean>

    fun attachSurface(surfaceView: SurfaceView)

    fun detachSurface(surfaceView: SurfaceView)

    /** Plays the clip of [slideIndex] from its start. */
    fun playSlide(slideIndex: Int)

    /** Whether the story is in front and not held. */
    fun setRunning(isRunning: Boolean)

    fun release()

    interface Factory {
        fun create(urls: List<String>): CollectiblesStoryVideoPlayer
    }
}