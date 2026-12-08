package com.tangem.core.media

import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.media3.common.Player

/**
 * Binds [player] to the screen's SurfaceView or TextureView and releases both off the frames of the exit transition.
 */
internal class VideoSurfaceBinding(
    private val player: Player,
    private val teardownScheduler: VideoTeardownScheduler,
) {

    private var attachedView: View? = null

    val isAttached: Boolean
        get() = attachedView != null

    var isReleased: Boolean = false
        private set

    /** @return `false` once released. */
    fun attach(videoView: View): Boolean {
        // A screen animating away can still compose a surface, and binding it would cancel the scheduled release.
        if (isReleased) return false
        teardownScheduler.cancel()
        attachedView = videoView
        when (videoView) {
            is SurfaceView -> player.setVideoSurfaceView(videoView)
            is TextureView -> player.setVideoTextureView(videoView)
            else -> error("Unsupported video view: ${videoView::class.java.name}")
        }
        return true
    }

    fun detach(videoView: View) {
        // A replacement may already be attached.
        if (attachedView !== videoView) return
        attachedView = null
        // The unqualified clearVideoSurface() would drop someone else's surface.
        teardownScheduler.schedule {
            when (videoView) {
                is SurfaceView -> player.clearVideoSurfaceView(videoView)
                is TextureView -> player.clearVideoTextureView(videoView)
            }
        }
    }

    fun release() {
        isReleased = true
        attachedView = null
        // The release clears the surface too.
        teardownScheduler.cancel()
        teardownScheduler.schedule { player.release() }
    }
}