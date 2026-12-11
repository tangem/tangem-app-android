package com.tangem.features.feed.components.v2.blocks

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.feed.components.v2.blocks.model.FeedVideoBannerModel
import com.tangem.features.feed.components.v2.blocks.model.bannerVideoConditions
import com.tangem.features.feed.ui.v2.FeedVideoBanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * A feed block's looping video card. The video plays while the block is visible, the screen is resumed, the sheet is open, the row is
 * settled and the card is on screen. A push off the feed pauses the screen before the zoom starts, so the zoom
 * leaves from the poster without the parent stopping the video.
 */
@Suppress("LongParameterList")
internal class FeedVideoBannerComponent(
    context: AppComponentContext,
    params: Params,
    isBlockVisible: Flow<Boolean>,
    shtorkaExpansion: Flow<ShtorkaExpansion>,
    isOnScreen: Flow<Boolean>,
    isRowSettled: Flow<Boolean>,
    private val onClick: () -> Unit,
) : ComposableContentComponent, AppComponentContext by context {

    private val model: FeedVideoBannerModel = getOrCreateModel(params = params)

    init {
        val isSheetOpened = shtorkaExpansion
            .map { expansion -> expansion != ShtorkaExpansion.PILL }
            .distinctUntilChanged()

        lifecycle.bannerVideoConditions(
            isBlockVisible = isBlockVisible,
            isSheetOpened = isSheetOpened,
            isOnScreen = isOnScreen,
            isRowSettled = isRowSettled,
        )
            .onEach(model::onConditionsChange)
            .launchIn(componentScope)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val state by model.state.collectAsStateWithLifecycle()

        FeedVideoBanner(state = state, onClick = onClick, modifier = modifier)
    }

    /** @property video a square [FeedVideoBannerModel.FRAME_SIZE] clip */
    data class Params(
        val caption: TextReference,
        val message: TextReference,
        @DrawableRes val poster: Int,
        @RawRes val video: Int,
        val diagnosticsSubject: String,
    )

    companion object {
        const val KEY = "video_banner"
    }
}