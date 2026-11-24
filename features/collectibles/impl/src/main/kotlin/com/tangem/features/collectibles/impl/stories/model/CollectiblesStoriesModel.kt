package com.tangem.features.collectibles.impl.stories.model

import android.view.SurfaceView
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.decompose.navigation.Router
import com.tangem.features.collectibles.impl.stories.model.converter.CollectiblesStoriesUMConverter
import com.tangem.features.collectibles.impl.stories.ui.state.CollectiblesStoriesUM
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoriesVideos
import com.tangem.features.collectibles.impl.stories.video.CollectiblesStoryVideoPlayer
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// TODO: move the story to stories-v2 once its contract has per-slide actions, next/close targets and hold
@ModelScoped
internal class CollectiblesStoriesModel @Inject constructor(
    private val router: Router,
    videoPlayerFactory: CollectiblesStoryVideoPlayer.Factory,
    override val dispatchers: CoroutineDispatcherProvider,
) : Model() {

    val uiState: StateFlow<CollectiblesStoriesUM>
        field = MutableStateFlow(
            CollectiblesStoriesUMConverter().convert(
                value = CollectiblesStoriesUMConverter.Callbacks(
                    onNextSlideClick = ::onNextSlideClick,
                    onPreviousSlideClick = ::onPreviousSlideClick,
                    onContinueClick = ::onContinueClick,
                    onCloseClick = ::onCloseClick,
                    onHoldChange = ::onHoldChange,
                    onSurfaceAttach = ::onSurfaceAttach,
                    onSurfaceDetach = ::onSurfaceDetach,
                ),
            ),
        )

    private val videoPlayer = videoPlayerFactory.create(urls = CollectiblesStoriesVideos.urls)
    private var isHeld = false
    private var isInForeground = true

    init {
        modelScope.launch {
            videoPlayer.isWaitingForVideo.collect { isWaiting ->
                uiState.update { it.copy(isWaitingForVideo = isWaiting) }
            }
        }
        videoPlayer.playSlide(slideIndex = 0)
    }

    fun setInForeground(inForeground: Boolean) {
        isInForeground = inForeground
        uiState.update { it.copy(isInForeground = inForeground) }
        videoPlayer.setRunning(isVideoRunning())
    }

    override fun onDestroy() {
        videoPlayer.release()
        super.onDestroy()
    }

    private fun onNextSlideClick() {
        val state = uiState.value
        if (state.currentIndex == state.slides.lastIndex) return

        showSlide(state.currentIndex + 1)
    }

    private fun onPreviousSlideClick() {
        val state = uiState.value
        if (state.currentIndex == 0) return

        showSlide(state.currentIndex - 1)
    }

    private fun onContinueClick() {
        val state = uiState.value

        if (state.currentIndex == state.slides.lastIndex) {
            router.pop()
        } else {
            onNextSlideClick()
        }
    }

    private fun onCloseClick() {
        router.pop()
    }

    private fun onHoldChange(isHeld: Boolean) {
        this.isHeld = isHeld
        videoPlayer.setRunning(isVideoRunning())
    }

    private fun onSurfaceAttach(surfaceView: SurfaceView) {
        videoPlayer.attachSurface(surfaceView)
    }

    private fun onSurfaceDetach(surfaceView: SurfaceView) {
        videoPlayer.detachSurface(surfaceView)
    }

    private fun showSlide(index: Int) {
        uiState.update { it.copy(currentIndex = index) }
        videoPlayer.playSlide(slideIndex = index)
    }

    private fun isVideoRunning(): Boolean = !isHeld && isInForeground
}