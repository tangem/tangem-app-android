package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.media.LoopingVideoState
import com.tangem.core.media.VideoFrameSize
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.feed.impl.R
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val predictionsAvailability: PredictionsAvailability,
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase,
    featureToggles: PolymarketFeatureToggles,
    private val videoFactory: LoopingVideoController.Factory,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val isVideoBannerEnabled: Boolean = featureToggles.isPolymarketPhaseTwoEnabled

    val bannerVideoState: StateFlow<LoopingVideoState?>
        field = MutableStateFlow(null)

    val isBannerVideoShown: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val isExperimentOn = MutableStateFlow(false)

    private var bannerVideo: LoopingVideoController? = null

    init {
        isExperimentOn
            .flatMapLatest(observePredictionsFeedAvailability::invoke)
            .onEach { isVisible.value = it }
            .launchIn(modelScope)
        refreshVisibility()
    }

    fun refreshVisibility() {
        modelScope.launch {
            isExperimentOn.value = predictionsAvailability.isAvailable()
        }
    }

    fun onBannerVideoConditionsChange(conditions: BannerVideoConditions) {
        if (!isVideoBannerEnabled || !modelScope.isActive) return
        if (conditions.isShown) createBannerVideoIfAbsent()
        isBannerVideoShown.value = conditions.isShown
        bannerVideo?.setRunning(isRunning = conditions.isRunning)
    }

    fun hideBannerVideo() {
        isBannerVideoShown.value = false
        bannerVideo?.setRunning(isRunning = false)
    }

    override fun onDestroy() {
        bannerVideo?.release()
        super.onDestroy()
    }

    private fun createBannerVideoIfAbsent() {
        if (bannerVideo != null) return
        val video = videoFactory.create(
            scope = modelScope,
            videoRes = R.raw.polymarket_feed_banner,
            frameSize = BANNER_VIDEO_SIZE,
            diagnosticsSubject = BANNER_VIDEO_DIAGNOSTICS_SUBJECT,
        )
        bannerVideo = video
        video.state.onEach { bannerVideoState.value = it }.launchIn(modelScope)
    }

    private companion object {
        val BANNER_VIDEO_SIZE = VideoFrameSize(width = 840, height = 840)
        const val BANNER_VIDEO_DIAGNOSTICS_SUBJECT = "Polymarket feed banner video"
    }
}