package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.model.ParamsContainer
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.core.media.VideoSurfaceState
import com.tangem.features.feed.components.v2.blocks.FeedVideoBannerComponent
import com.tangem.features.feed.ui.v2.state.FeedVideoBannerUM
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import javax.inject.Inject

/** The player is created on the first show and lives until the model is destroyed. */
@Stable
@ModelScoped
internal class FeedVideoBannerModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    paramsContainer: ParamsContainer,
    private val videoFactory: LoopingVideoController.Factory,
) : Model() {

    private val params = paramsContainer.require<FeedVideoBannerComponent.Params>()

    private val videoState = MutableStateFlow<LoopingVideoState?>(null)

    private val isShown = MutableStateFlow(false)

    private var controller: LoopingVideoController? = null

    val state: StateFlow<FeedVideoBannerUM> = combine(videoState, isShown) { video, isShown ->
        createState(video = video?.takeIf { isShown && it.isMotionEnabled && !it.isFailed }?.surface)
    }.stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = createState(video = null))

    fun onConditionsChange(conditions: BannerVideoConditions) {
        if (!modelScope.isActive) return
        if (conditions.isShown) createIfAbsent()
        isShown.value = conditions.isShown
        controller?.setRunning(isRunning = conditions.isRunning)
    }

    override fun onDestroy() {
        controller?.release()
        super.onDestroy()
    }

    private fun createIfAbsent() {
        if (controller != null) return
        val video = videoFactory.create(
            scope = modelScope,
            videoRes = params.video,
            frameSize = FRAME_SIZE,
            diagnosticsSubject = params.diagnosticsSubject,
        )
        controller = video
        video.state.onEach { videoState.value = it }.launchIn(modelScope)
    }

    private fun createState(video: VideoSurfaceState?) = FeedVideoBannerUM(
        caption = params.caption,
        message = params.message,
        poster = params.poster,
        video = video,
    )

    companion object {
        val FRAME_SIZE = VideoFrameSize(width = 840, height = 840)
    }
}