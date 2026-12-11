package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.pushZooming
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.polymarket.usecase.ObservePredictionsFeedAvailabilityUseCase
import com.tangem.features.feed.components.v2.blocks.FeedVideoBannerComponent
import com.tangem.features.feed.components.v2.blocks.PredictionsBlockComponent
import com.tangem.features.feed.impl.R
import com.tangem.features.polymarket.api.PolymarketEntrySource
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
import com.tangem.core.res.R as CoreResR

@Stable
@ModelScoped
@OptIn(ExperimentalCoroutinesApi::class)
internal class PredictionsBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    private val router: Router,
    private val predictionsAvailability: PredictionsAvailability,
    private val observePredictionsFeedAvailability: ObservePredictionsFeedAvailabilityUseCase,
    featureToggles: PolymarketFeatureToggles,
) : Model() {

    val isVisible: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val isVideoBannerEnabled: Boolean = featureToggles.isPolymarketPhaseTwoEnabled

    val bannerParams = FeedVideoBannerComponent.Params(
        caption = resourceReference(CoreResR.string.prediction_feed_banner_caption),
        message = resourceReference(CoreResR.string.prediction_feed_banner_message),
        poster = R.drawable.ill_polymarket_feed_banner_poster,
        video = R.raw.polymarket_feed_banner,
        diagnosticsSubject = "Polymarket feed banner video",
    )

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

    fun onClick() {
        router.pushZooming(
            route = PolymarketFeatureEntry(entrySource = PolymarketEntrySource.TANGEM_FEED),
            sourceKey = PredictionsBlockComponent.SHARED_TRANSITION_KEY,
        )
    }
}