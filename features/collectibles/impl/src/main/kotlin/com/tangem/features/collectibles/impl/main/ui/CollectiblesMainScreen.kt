package com.tangem.features.collectibles.impl.main.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.components.containers.pullToRefresh.TangemPullToRefreshSlidingContainer
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.res.LocalHazeState
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.collectibles.impl.discovery.CollectiblesDiscoveryComponent
import com.tangem.features.collectibles.impl.discovery.ui.isCollectiblesTabBandPinned
import com.tangem.features.collectibles.impl.discovery.ui.state.CollectiblesDiscoveryUM
import com.tangem.features.collectibles.impl.main.ui.components.CollectiblesLeadingBlocks
import com.tangem.features.collectibles.impl.main.ui.components.CollectiblesMainList
import com.tangem.features.collectibles.impl.main.ui.components.CollectiblesMainMenu
import com.tangem.features.collectibles.impl.main.ui.components.CollectiblesPinnedHeader
import com.tangem.features.collectibles.impl.main.ui.components.CollectiblesSearchFooter
import com.tangem.features.collectibles.impl.main.ui.components.MainListKeys
import com.tangem.features.collectibles.impl.main.ui.components.rememberFillerHeight
import com.tangem.features.collectibles.impl.main.ui.components.rememberListFill
import com.tangem.features.collectibles.impl.main.ui.components.rememberRestingFooterHeight
import com.tangem.features.collectibles.impl.main.ui.state.CollectiblesMainUM
import dev.chrisbanes.haze.rememberHazeState

@Composable
internal fun CollectiblesMainScreen(
    state: CollectiblesMainUM,
    pullToRefresh: PullToRefreshConfig,
    discoveryComponent: CollectiblesDiscoveryComponent,
    discoveryState: CollectiblesDiscoveryUM,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSearchActive = discoveryState.isSearchMode
    val mainListState = rememberLazyListState()
    val searchEntry = rememberSearchEntry(
        mainListState = mainListState,
        isSearchActive = isSearchActive,
        hasTabs = discoveryState.hasTabs,
    )
    val listState = if (isSearchActive) searchEntry.listState else mainListState
    val lead = rememberSearchLead(
        mainListState = mainListState,
        searchEntry = searchEntry,
        isSearchActive = isSearchActive,
    )
    val tabScrollState = discoveryComponent.tabScrollState
    val focusRequester = remember { FocusRequester() }
    var footerHeight by remember { mutableIntStateOf(0) }
    val restingFooterHeight = rememberRestingFooterHeight(isSearchActive = isSearchActive, footerHeight = footerHeight)
    val isTabBandPinned by remember(mainListState) {
        derivedStateOf { mainListState.isCollectiblesTabBandPinned(headerKey = MainListKeys.HEADER) }
    }
    val shouldShowPinnedTabs = isTabBandPinned && !isSearchActive && discoveryState.hasTabs

    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            CollectiblesTopBar(
                state = state,
                isBalanceShown = isTabBandPinned || isSearchActive,
                onBackClick = onBackClick,
            )
        },
        overlay = { contentPadding ->
            CollectiblesPinnedHeader(
                tabs = discoveryState.tabs,
                scrollState = tabScrollState,
                topPadding = contentPadding.calculateTopPadding(),
                isPinned = shouldShowPinnedTabs,
            )
            CollectiblesSearchFooter(
                state = discoveryState.search,
                focusRequester = focusRequester,
                isShown = discoveryState.hasSearchableCatalogue,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { size -> footerHeight = size.height },
            )
        },
    ) { contentPadding ->
        val footerInset = if (isSearchActive) footerHeight else restingFooterHeight
        val bottomInset = with(LocalDensity.current) { footerInset.toDp() } + 12.dp

        RefreshableList(
            state = state,
            pullToRefresh = pullToRefresh,
            discoveryComponent = discoveryComponent,
            discoveryState = discoveryState,
            listState = listState,
            lead = CollectiblesLeadingBlocks(
                areShown = lead.areShown,
                isTabBandPinned = isTabBandPinned,
                alpha = lead.alpha,
            ),
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = bottomInset,
            ),
        )
    }
}

@Composable
private fun CollectiblesTopBar(state: CollectiblesMainUM, isBalanceShown: Boolean, onBackClick: () -> Unit) {
    TangemTopNavigation(
        title = state.title,
        subtitle = if (isBalanceShown) state.balance.fiatPlain else null,
        contentAlign = TangemTopNavigation.ContentAlign.Center,
        fadeEnabled = false,
        onBack = onBackClick,
        endButton = { CollectiblesMainMenu(menu = state.menu) },
    )
}

@Suppress("LongParameterList")
@Composable
private fun RefreshableList(
    state: CollectiblesMainUM,
    pullToRefresh: PullToRefreshConfig,
    discoveryComponent: CollectiblesDiscoveryComponent,
    discoveryState: CollectiblesDiscoveryUM,
    listState: LazyListState,
    lead: CollectiblesLeadingBlocks,
    contentPadding: PaddingValues,
) {
    val isSearchActive = discoveryState.isSearchMode

    FirstRowOnReloadEffect(
        listState = listState,
        isReloading = (discoveryState.content as? CollectiblesDiscoveryUM.ContentUM.Content)?.isReloading == true,
        isEnteringSearch = isSearchActive && lead.areShown,
    )

    val fill = rememberListFill(
        listState = listState,
        rowCount = (discoveryState.content as? CollectiblesDiscoveryUM.ContentUM.Content)?.rows?.size ?: 0,
        hasTabs = discoveryState.hasTabs,
        isSearchActive = isSearchActive,
    )
    val fillerHeight = rememberFillerHeight(
        fill = fill,
        isSearchActive = isSearchActive,
        isEnteringSearch = lead.areShown,
    )

    MaterialBackdrop {
        TangemPullToRefreshSlidingContainer(
            config = if (isSearchActive) pullToRefresh.copy(isRefreshing = false) else pullToRefresh,
            indicatorOffset = contentPadding.calculateTopPadding(),
        ) {
            Box(modifier = Modifier.nestedScroll(rememberPullToRefreshBlocker(isBlocked = isSearchActive))) {
                CollectiblesMainList(
                    state = state,
                    discoveryComponent = discoveryComponent,
                    discoveryState = discoveryState,
                    listState = listState,
                    lead = lead,
                    fillerHeight = fillerHeight,
                    statusHeight = fill.statusHeight,
                    contentPadding = contentPadding,
                )
            }
        }
    }
}

@Composable
private fun rememberPullToRefreshBlocker(isBlocked: Boolean): NestedScrollConnection {
    val currentIsBlocked by rememberUpdatedState(isBlocked)
    return remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (currentIsBlocked) available else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (currentIsBlocked) available else Velocity.Zero
        }
    }
}

private val CollectiblesDiscoveryUM.hasTabs: Boolean
    get() = tabs !is CollectiblesDiscoveryUM.TabsUM.Hidden

/**
 * Material elements inside the scaffold content can't blur the scaffold's own haze source (Haze skips
 * an ancestor source of the same state), so they get a separate state backed by the plain background.
 */
@Composable
private fun MaterialBackdrop(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val buttonsHazeState = rememberHazeState()
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(TangemTheme.colors3.bg.primary)
                .hazeSourceTangem(state = buttonsHazeState, zIndex = -1f),
        )
        CompositionLocalProvider(LocalHazeState provides buttonsHazeState, content = content)
    }
}