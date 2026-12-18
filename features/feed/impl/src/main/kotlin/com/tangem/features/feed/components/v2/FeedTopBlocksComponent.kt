package com.tangem.features.feed.components.v2

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.context.child
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableContentComponent
import com.tangem.core.ui.ds2.shtorka.ShtorkaExpansion
import com.tangem.feature.walletsettings.component.AddAccountTypeComponent
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorComponent
import com.tangem.features.feed.components.v2.blocks.*
import com.tangem.features.feed.components.v2.blocks.analytics.FeedBlocksAnalytics
import com.tangem.features.feed.components.v2.blocks.analytics.FeedProductCardsByBlockKey
import com.tangem.features.feed.components.v2.blocks.analytics.shownProductCards
import com.tangem.features.feed.components.v2.blocks.order.FeedTopBlocksSessionModel
import com.tangem.features.feed.components.v2.blocks.order.leadingProductCardOnceSeen
import com.tangem.features.feed.ui.v2.FeedTopBlocksContent
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.take

/**
 * "Part 1" of the Shtorka 2.0 feed: the horizontally scrollable row of top blocks.
 *
 * The row is a host for contributed blocks and knows nothing about any of them — each block is a
 * component of its own that decides when it is shown and what it draws (see [FeedBlock]), so a new
 * card touches only its own files and the list below.
 *
 * Order is the declaration order of [blocks] — a host decision, like `FeedTabsOrder` for the tabs — except for the
 * product cards (Pay, Earn, Predict, Packs, Referral), which follow it shifted to start after the card the previous
 * session led with (see [FeedTopBlocksSessionModel]).
 */
@Stable
internal class FeedTopBlocksComponent(
    context: AppComponentContext,
    params: Params,
    portfolioSelectorComponentFactory: PortfolioSelectorComponent.Factory,
    addAccountTypeComponentFactory: AddAccountTypeComponent.Factory,
    private val blocksAnalytics: FeedBlocksAnalytics,
    private val onUse: () -> Unit,
) : ComposableContentComponent, AppComponentContext by context {

    private val sessionModel: FeedTopBlocksSessionModel = getOrCreateModel()

    private val blocksOnScreen = MutableStateFlow<Set<String>>(emptySet())
    private val isRowSettled = MutableStateFlow(false)
    private val isAutoScrollHintAllowed = combine(
        blocksAnalytics.shtorkaExpansion,
        isRowSettled,
    ) { expansion, isSettled ->
        expansion != ShtorkaExpansion.PILL && isSettled
    }.stateIn(scope = componentScope, started = SharingStarted.Eagerly, initialValue = false)

    private val blocks: List<FeedBlock> = listOf(
        ForYouBlockComponent(
            context = child(key = ForYouBlockComponent.KEY),
            isTile = params.isServicesBlockEnabled,
            blocksAnalytics = blocksAnalytics,
        ),
        if (params.isServicesBlockEnabled) {
            ServicesBlockComponent(context = child(key = ServicesBlockComponent.KEY))
        } else {
            AddAccountBlockComponent(
                context = child(key = AddAccountBlockComponent.KEY),
                portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
                addAccountTypeComponentFactory = addAccountTypeComponentFactory,
                blocksAnalytics = blocksAnalytics,
            )
        },
        TangemPayBlockComponent(
            context = child(key = TangemPayBlockComponent.KEY),
            blocksAnalytics = blocksAnalytics,
        ),
        EarnBlockComponent(
            context = child(key = EarnBlockComponent.KEY),
            callbacks = params.callbacks,
            blocksAnalytics = blocksAnalytics,
        ),
        PredictionsBlockComponent(
            context = child(key = PredictionsBlockComponent.KEY),
            shtorkaExpansion = blocksAnalytics.shtorkaExpansion,
            isOnScreen = blocksOnScreen.map { keys -> PredictionsBlockComponent.KEY in keys },
            isRowSettled = isRowSettled,
            blocksAnalytics = blocksAnalytics,
        ),
        CollectiblesBlockComponent(
            context = child(key = CollectiblesBlockComponent.KEY),
            portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
            shtorkaExpansion = blocksAnalytics.shtorkaExpansion,
            isOnScreen = blocksOnScreen.map { keys -> CollectiblesBlockComponent.KEY in keys },
            isRowSettled = isRowSettled,
            blocksAnalytics = blocksAnalytics,
        ),
        ReferralBlockComponent(
            context = child(key = ReferralBlockComponent.KEY),
            portfolioSelectorComponentFactory = portfolioSelectorComponentFactory,
            blocksAnalytics = blocksAnalytics,
        ),
    )

    // Held back until the session order is known, so the row never reshuffles under the user
    private val visibleBlocks: StateFlow<ImmutableList<FeedBlock>> = combine(
        flow = combine(flows = blocks.map { it.isVisible }) { visibility ->
            blocks.filterIndexed { index, _ -> visibility[index] }
        },
        flow2 = sessionModel.productCardKeys.filterNotNull(),
    ) { visible, productCardKeys ->
        val (productCards, others) = visible.partition { it.key in FeedProductCardsByBlockKey }
        (others + productCards.sortedBy { productCardKeys.indexOf(it.key) }).toImmutableList()
    }.stateIn(scope = componentScope, started = SharingStarted.Eagerly, initialValue = persistentListOf())

    init {
        // The leader counts once the user actually sees product cards, not when the row is merely assembled
        combine(blocksOnScreen, blocksAnalytics.shtorkaExpansion, visibleBlocks) { onScreen, expansion, visible ->
            leadingProductCardOnceSeen(
                visibleBlockKeys = visible.map { it.key },
                blockKeysOnScreen = onScreen,
                expansion = expansion,
            )
        }
            .filterNotNull()
            .take(1)
            .onEach(sessionModel::onFirstProductCardShown)
            .launchIn(componentScope)

        combine(blocksOnScreen, blocksAnalytics.shtorkaExpansion, ::shownProductCards)
            .onEach { productCards -> productCards.forEach(blocksAnalytics::onProductCardShown) }
            .launchIn(componentScope)
    }

    fun setRowSettled(isSettled: Boolean) {
        isRowSettled.value = isSettled
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val visible by visibleBlocks.collectAsStateWithLifecycle()
        val isHintAllowed by isAutoScrollHintAllowed.collectAsStateWithLifecycle()

        FeedTopBlocksContent(
            blocks = visible,
            onBlocksOnScreenChange = { keys -> blocksOnScreen.value = keys },
            isAutoScrollHintAllowed = isHintAllowed,
            useAutoScrollHint = sessionModel::useAutoScrollHint,
            onUse = onUse,
            modifier = modifier,
        )
        // Outside the row: it is lazy, so a card scrolled out of sight would take its sheet with it.
        // Drawn for every block, not only the visible ones — a block that hides itself while its
        // sheet is up should not yank the sheet away from under the user.
        blocks.forEach { block -> key(block.key) { block.Overlay() } }
    }

    data class Params(
        val callbacks: FeedBlockModalCallbacks,
        val isServicesBlockEnabled: Boolean,
    )
}