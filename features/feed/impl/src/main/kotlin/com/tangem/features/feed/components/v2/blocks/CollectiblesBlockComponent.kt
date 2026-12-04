package com.tangem.features.feed.components.v2.blocks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.extensions.compose.subscribeAsState
import com.arkivanov.decompose.router.slot.childSlot
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.childByContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.core.ui.utils.zoomTransitionSource
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.feed.components.v2.blocks.model.CollectiblesBlockModel
import com.tangem.features.feed.components.v2.blocks.model.bannerVideoConditions
import com.tangem.features.feed.ui.v2.FeedBlockShape
import com.tangem.features.feed.ui.v2.FeedVideoBanner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * Entry into Collectibles, and the wallet chooser it opens when more than one wallet is eligible —
 * see [CollectiblesBlockModel] for how the wallet and the screen are settled.
 */
internal class CollectiblesBlockComponent(
    context: AppComponentContext,
    private val portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
    shtorkaExpansion: StateFlow<ShtorkaExpansion>,
    isOnScreen: Flow<Boolean>,
    isRowSettled: Flow<Boolean>,
) : FeedBlockComponent(context = context, key = KEY) {

    private val model: CollectiblesBlockModel = getOrCreateModel()

    override val size: FeedBlock.Size = FeedBlock.Size.Large

    override val isVisible: StateFlow<Boolean> = model.isVisible

    private val bottomSheetSlot = childSlot(
        source = model.bottomSheetNavigation,
        serializer = null,
        handleBackButton = false,
    ) { _, componentContext -> walletSelectorChild(componentContext) }

    init {
        lifecycle.bannerVideoConditions(
            isSheetOpened = shtorkaExpansion
                .map { expansion -> expansion != ShtorkaExpansion.PILL }
                .distinctUntilChanged(),
            isOnScreen = isOnScreen,
            isRowSettled = isRowSettled,
        )
            .onEach(model::onBannerVideoConditionsChange)
            .launchIn(componentScope)
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val banner by model.bannerState.collectAsStateWithLifecycle()

        FeedVideoBanner(
            state = banner,
            modifier = modifier.zoomTransitionSource(key = SHARED_TRANSITION_KEY, shape = FeedBlockShape),
        )
    }

    @Composable
    override fun Overlay() {
        val bottomSheet by bottomSheetSlot.subscribeAsState()

        bottomSheet.child?.instance?.BottomSheet()

        AfterModalsClosed(pending = model.walletAwaitingSheetClose, onClose = model::onWalletSheetClosed)
    }

    private fun walletSelectorChild(componentContext: ComponentContext): ComposableBottomSheetComponent =
        portfolioSelectorComponentFactory.create(
            context = childByContext(componentContext),
            params = PortfolioSelectorComponent.Params(
                portfolioFetcher = model.portfolioFetcher,
                controller = model.portfolioSelectorController,
                bsCallback = model.portfolioSelectorCallback,
                settings = PortfolioSelectorComponent.Settings(isWalletSelectionOnly = true, isDs3Modal = true),
            ),
        )

    /** The block's only sheet: the chooser of the wallet the collectibles open on. */
    data object WalletSelectorConfig

    companion object {
        const val KEY = "collectibles"
        const val SHARED_TRANSITION_KEY = "feed_collectibles_block"
    }
}