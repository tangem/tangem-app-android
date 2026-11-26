package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.tabnavigation.TangemTabNavigation
import com.tangem.core.ui.extensions.TextReference
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketLiveCryptoChart
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoBodyUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoChartSetup
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoQuickBetUM
import com.tangem.features.polymarket.impl.details.ui.EVENT_DETAILS_HEADER_KEY
import com.tangem.features.polymarket.impl.details.ui.EventDetailsErrorState
import com.tangem.features.polymarket.impl.details.ui.EventIcon
import com.tangem.features.polymarket.impl.details.ui.PolymarketEventDetailsScaffold
import com.tangem.features.polymarket.impl.details.ui.summarySection

/** How far behind the clock the chart draws; the price shown above it has to lag by the same amount. */
internal const val CRYPTO_CHART_RENDER_DELAY_MILLIS = 2_500L

private const val CHART_VISIBLE_MILLIS = 120_000L
private const val ENDED_TABS_ALPHA = 0.4f

private val ChartTimeRange: (Long) -> PolymarketCryptoChart.TimeRange = { time ->
    PolymarketCryptoChart.TimeRange(startMillis = time - CHART_VISIBLE_MILLIS, endMillis = time)
}

@Suppress("LongParameterList")
@Composable
internal fun PolymarketCryptoEventScreen(
    state: PolymarketCryptoEventUM,
    chartSetup: PolymarketCryptoChartSetup,
    onBackClick: () -> Unit,
    onRetryClick: () -> Unit,
    onGoToLiveClick: () -> Unit,
    onOutcomeClick: (String) -> Unit,
    onQuickBetClick: (String, PolymarketCryptoQuickBetUM.Action) -> Unit,
    onQuickBetDismiss: () -> Unit,
    onReadMoreClick: () -> Unit,
    onResolutionSourceClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val content = state as? PolymarketCryptoEventUM.Content
    PolymarketEventDetailsScaffold(
        modifier = modifier,
        listState = listState,
        title = content?.title,
        categoryLabel = content?.categoryLabel,
        onBackClick = onBackClick,
        icon = { EventIcon(iconUrl = content?.iconUrl, size = 40.dp) },
        footer = {
            when (state) {
                PolymarketCryptoEventUM.Loading -> PolymarketCryptoEventFooterSkeleton()
                PolymarketCryptoEventUM.Error -> Unit
                is PolymarketCryptoEventUM.Content -> PolymarketCryptoEventFooter(
                    state = state.footer,
                    eventTitle = state.title,
                    onGoToLiveClick = onGoToLiveClick,
                    onOutcomeClick = onOutcomeClick,
                    onQuickBetClick = onQuickBetClick,
                    onQuickBetDismiss = onQuickBetDismiss,
                )
            }
        },
    ) { padding ->
        when (state) {
            PolymarketCryptoEventUM.Loading -> PolymarketCryptoEventSkeleton(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
            PolymarketCryptoEventUM.Error -> EventDetailsErrorState(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onRetryClick = onRetryClick,
            )
            is PolymarketCryptoEventUM.Content -> ContentState(
                state = state,
                chartSetup = chartSetup,
                listState = listState,
                contentPadding = padding,
                onReadMoreClick = onReadMoreClick,
                onResolutionSourceClick = onResolutionSourceClick,
            )
        }
    }
}

@Suppress("LongParameterList")
@Composable
private fun ContentState(
    state: PolymarketCryptoEventUM.Content,
    chartSetup: PolymarketCryptoChartSetup,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onReadMoreClick: () -> Unit,
    onResolutionSourceClick: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = EVENT_DETAILS_HEADER_KEY) { PolymarketCryptoEventHeader(state = state) }
        item(key = "prices") {
            PolymarketCryptoPrices(
                priceToBeat = state.priceToBeat,
                currentPrice = state.currentPrice,
                isFinalPrice = state.isEnded,
                priceMove = state.priceMove,
                isPriceMoveBelowTitle = state.isPriceMoveBelowTitle,
            )
        }
        if (state.body != PolymarketCryptoBodyUM.None) {
            item(key = "body") { Body(state = state.body, eventTitle = state.title, chartSetup = chartSetup) }
        }
        if (state.tabs.isNotEmpty()) {
            item(key = "tabs") {
                TangemTabNavigation(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .alpha(if (state.isEnded) ENDED_TABS_ALPHA else 1f),
                    tabs = state.tabs,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                )
            }
        }
        summarySection(
            description = state.description,
            isDescriptionExpanded = state.isDescriptionExpanded,
            onReadMoreClick = onReadMoreClick,
            resolutionDate = state.resolutionDate,
            marketOpenedDate = state.marketOpenedDate,
            resolutionSource = state.resolutionSource,
            onResolutionSourceClick = onResolutionSourceClick,
        )
    }
}

@Composable
private fun Body(state: PolymarketCryptoBodyUM, eventTitle: TextReference, chartSetup: PolymarketCryptoChartSetup) {
    when (state) {
        PolymarketCryptoBodyUM.None -> Unit
        is PolymarketCryptoBodyUM.Chart -> PolymarketLiveCryptoChart(
            modifier = Modifier.padding(horizontal = 16.dp),
            points = state.points,
            targetPrice = state.targetPrice,
            windowId = state.chartId,
            timeRange = ChartTimeRange,
            timeProvider = chartSetup.timeProvider,
            targetLabel = state.targetLabel,
            emptyLabel = TextReference.EMPTY,
            formatPrice = chartSetup.formatPrice,
            formatTime = chartSetup.formatTime,
            freezeAtMillis = state.freezeAtMillis,
            renderDelayMillis = CRYPTO_CHART_RENDER_DELAY_MILLIS,
            minimumPriceSpan = state.minimumPriceSpan,
        )
        is PolymarketCryptoBodyUM.Result -> PolymarketCryptoResultCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            result = state.result,
            eventTitle = eventTitle,
        )
    }
}