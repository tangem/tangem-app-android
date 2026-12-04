package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.media.LoopingVideoController
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.pushZooming
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.feed.components.v2.blocks.PredictionsBlockComponent
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.v2.state.FeedVideoBannerUM
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import com.tangem.features.polymarket.api.PolymarketFeatureToggles
import com.tangem.features.polymarket.api.PredictionsAvailability
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import javax.inject.Inject

@Stable
@ModelScoped
@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val predictionsAvailability: PredictionsAvailability,
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase,
    featureToggles: PolymarketFeatureToggles,
    videoFactory: LoopingVideoController.Factory,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val isVideoBannerEnabled: Boolean = featureToggles.isPolymarketPhaseTwoEnabled

    private val banner = FeedVideoBannerController(
        videoFactory = videoFactory,
        scope = modelScope,
        spec = FeedVideoBannerSpec(
            caption = resourceReference(R.string.prediction_feed_banner_caption),
            message = resourceReference(R.string.prediction_feed_banner_message),
            poster = R.drawable.ill_polymarket_feed_banner_poster,
            video = R.raw.polymarket_feed_banner,
            diagnosticsSubject = "Polymarket feed banner video",
        ),
        onClick = ::onClick,
    )

    val bannerState: StateFlow<FeedVideoBannerUM> = banner.state

    private val isExperimentOn = MutableStateFlow(false)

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
        if (!isVideoBannerEnabled) return
        banner.onConditionsChange(conditions)
    }

    fun onClick() {
        banner.hide()
        router.pushZooming(
            route = PolymarketFeatureEntry(),
            sourceKey = PredictionsBlockComponent.SHARED_TRANSITION_KEY,
        )
    }

    override fun onDestroy() {
        banner.release()
        super.onDestroy()
    }
}