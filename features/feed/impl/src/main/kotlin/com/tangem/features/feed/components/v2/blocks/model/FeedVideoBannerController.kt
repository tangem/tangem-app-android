package com.tangem.features.feed.components.v2.blocks.model

import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.media.VideoSurfaceState
import com.tangem.features.feed.ui.v2.state.FeedVideoBannerUM
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive

/** A feed block's video banner: the player is created on the first show and lives until [release]. */
internal class FeedVideoBannerController(
    private val videoFactory: LoopingVideoController.Factory,
    private val scope: CoroutineScope,
    private val spec: FeedVideoBannerSpec,
    private val onClick: () -> Unit,
) {

    private val videoState = MutableStateFlow<LoopingVideoState?>(null)

    private val isShown = MutableStateFlow(false)

    private var controller: LoopingVideoController? = null

    val state: StateFlow<FeedVideoBannerUM> = combine(videoState, isShown) { video, isShown ->
        createState(video = video?.takeIf { isShown && it.isMotionEnabled && !it.isFailed }?.surface)
    }.stateIn(scope = scope, started = SharingStarted.Eagerly, initialValue = createState(video = null))

    fun onConditionsChange(conditions: BannerVideoConditions) {
        if (!scope.isActive) return
        if (conditions.isShown) createIfAbsent()
        isShown.value = conditions.isShown
        controller?.setRunning(isRunning = conditions.isRunning)
    }

    fun hide() {
        isShown.value = false
        controller?.setRunning(isRunning = false)
    }

    fun release() {
        controller?.release()
    }

    private fun createIfAbsent() {
        if (controller != null) return
        val video = videoFactory.create(
            scope = scope,
            videoRes = spec.video,
            frameSize = FRAME_SIZE,
            diagnosticsSubject = spec.diagnosticsSubject,
        )
        controller = video
        video.state.onEach { videoState.value = it }.launchIn(scope)
    }

    private fun createState(video: VideoSurfaceState?) = FeedVideoBannerUM(
        caption = spec.caption,
        message = spec.message,
        poster = spec.poster,
        video = video,
        onClick = onClick,
    )

    companion object {
        val FRAME_SIZE = VideoFrameSize(width = 840, height = 840)
    }
}