package com.tangem.features.feed.components.v2.blocks

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.essenty.lifecycle.doOnPause
import com.arkivanov.essenty.lifecycle.doOnResume
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.navigation.pushZooming
import com.tangem.core.ui.components.account.PredictionAccountIcon
import com.tangem.core.ui.ds2.ambient.TangemAmbientBackground
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.PredictionTestTags
import com.tangem.core.ui.utils.zoomTransitionSource
import com.tangem.features.feed.components.v2.blocks.model.BannerVideoConditions
import com.tangem.features.feed.components.v2.blocks.model.PredictionsBlockModel
import com.tangem.features.feed.impl.R
import com.tangem.features.feed.ui.v2.FeedBlockIconBadge
import com.tangem.features.feed.ui.v2.FeedBlockShape
import com.tangem.features.feed.ui.v2.FeedPromoCard
import com.tangem.features.feed.ui.v2.PredictionsVideoBanner
import com.tangem.features.polymarket.api.PolymarketFeatureEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Predictions pitch; whether it is offered at all is decided by [PredictionsBlockModel]. */
internal class PredictionsBlockComponent(
    context: AppComponentContext,
    shtorkaExpansion: StateFlow<ShtorkaExpansion>,
    isOnScreen: Flow<Boolean>,
    isRowSettled: Flow<Boolean>,
) : FeedBlockComponent(context = context, key = KEY) {

    private val model: PredictionsBlockModel = getOrCreateModel()

    private val isScreenResumed = MutableStateFlow(false)

    override val size: FeedBlock.Size = FeedBlock.Size.Large

    override val isVisible: StateFlow<Boolean> = model.isVisible

    init {
        val isSheetOpened = shtorkaExpansion
            .map { expansion -> expansion != ShtorkaExpansion.PILL }
            .distinctUntilChanged()

        isSheetOpened
            .filter { isOpened -> isOpened }
            .onEach { model.refreshVisibility() }
            .launchIn(componentScope)

        lifecycle.doOnResume { isScreenResumed.value = true }
        lifecycle.doOnPause { isScreenResumed.value = false }

        combine(
            flow = isScreenResumed,
            flow2 = isOnScreen,
            flow3 = isSheetOpened,
            flow4 = isRowSettled,
            transform = ::BannerVideoConditions,
        )
            .distinctUntilChanged()
            .onEach(model::onBannerVideoConditionsChange)
            .launchIn(componentScope)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val cardModifier = modifier
            .testTag(PredictionTestTags.FEED_BANNER)
            .zoomTransitionSource(key = SHARED_TRANSITION_KEY, shape = FeedBlockShape)

        if (model.isVideoBannerEnabled) {
            VideoBanner(modifier = cardModifier)
        } else {
            FeedPromoCard(
                title = stringResourceSafe(R.string.prediction_main_title),
                description = stringResourceSafe(R.string.prediction_account_subtitle),
                ambientVariant = TangemAmbientBackground.Variant.Violet,
                onClick = ::openPredictions,
                modifier = cardModifier,
                icon = { PredictionsIcon() },
            )
        }
    }

    @Composable
    private fun VideoBanner(modifier: Modifier = Modifier) {
        val video by model.bannerVideoState.collectAsStateWithLifecycle()
        val isVideoShown by model.isBannerVideoShown.collectAsStateWithLifecycle()

        PredictionsVideoBanner(
            video = video?.takeIf { isVideoShown && it.isMotionEnabled && !it.isFailed }?.surface,
            onClick = ::openPredictions,
            modifier = modifier,
        )
    }

    private fun openPredictions() {
        model.hideBannerVideo()
        router.pushZooming(route = PolymarketFeatureEntry(), sourceKey = SHARED_TRANSITION_KEY)
    }

    companion object {
        const val KEY = "predictions"
        private const val SHARED_TRANSITION_KEY = "feed_predictions_block"
    }
}

@Composable
private fun PredictionsIcon() {
    FeedBlockIconBadge(background = PredictionAccountIcon.color) {
        Icon(
            imageVector = PredictionAccountIcon.imageVector,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.staticDark,
            // The illustration's 48 canvas keeps the glyph the size the 24 icons had in this badge
            modifier = Modifier.requiredSize(48.dp),
        )
    }
}