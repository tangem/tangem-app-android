package com.tangem.features.collectibles.impl.stories.video

import android.content.Context
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.tangem.core.media.RemoteClipCache
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

@Suppress("DEPRECATION")
@OptIn(UnstableApi::class)
internal class DefaultCollectiblesStoryVideoPlayer(
    context: Context,
    cache: RemoteClipCache,
    urls: List<String>,
) : CollectiblesStoryVideoPlayer {

    override val isWaitingForVideo: StateFlow<Boolean>
        field = MutableStateFlow(true)

    private var isRunning = true

    /** The clip played out and stays on its last frame until [playSlide] picks the next one. */
    private var isParkedAtClipEnd = false

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {
            if (isParkedAtClipEnd) redrawParkedFrame()
        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

        override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
    }

    private val player: ExoPlayer = ExoPlayer.Builder(
        context.applicationContext,
        DefaultRenderersFactory(context.applicationContext).setEnableDecoderFallback(true),
    )
        .setMediaSourceFactory(ProgressiveMediaSource.Factory(cache.dataSourceFactory))
        .build()
        .apply {
            repeatMode = Player.REPEAT_MODE_OFF
            volume = 0f
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            pauseAtEndOfMediaItems = true
            addListener(PlayerEvents())
        }

    init {
        player.setMediaItems(urls.map(MediaItem::fromUri))
        player.prepare()
    }

    override fun attachSurface(surfaceView: SurfaceView) {
        player.setVideoSurfaceView(surfaceView)
        surfaceView.holder.addCallback(surfaceCallback)
    }

    override fun detachSurface(surfaceView: SurfaceView) {
        surfaceView.holder.removeCallback(surfaceCallback)
        player.clearVideoSurfaceView(surfaceView)
    }

    override fun playSlide(slideIndex: Int) {
        isParkedAtClipEnd = false
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.seekTo(slideIndex, 0L)
        player.playWhenReady = isRunning
    }

    override fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning

        if (isParkedAtClipEnd) return

        player.playWhenReady = isRunning
    }

    override fun release() {
        player.release()
    }

    /**
     * A paused player renders the frame it decoded after a seek late or not at all, so the last moments of the clip are
     * played again instead: playback renders at once, and the clip pauses on its last frame as before.
     */
    private fun redrawParkedFrame() {
        val durationMs = player.duration
        if (durationMs == C.TIME_UNSET) return

        isParkedAtClipEnd = false
        player.seekTo((durationMs - REDRAW_OFFSET_MS).coerceAtLeast(0L))
        player.playWhenReady = isRunning
    }

    private inner class PlayerEvents : Player.Listener {

        override fun onPlaybackStateChanged(playbackState: Int) {
            isWaitingForVideo.value = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_ENDED) isParkedAtClipEnd = true
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                isParkedAtClipEnd = true
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            TangemLogger.e("Collectibles story video failed", error)
            isWaitingForVideo.value = false
        }
    }
}

private const val REDRAW_OFFSET_MS = 100L