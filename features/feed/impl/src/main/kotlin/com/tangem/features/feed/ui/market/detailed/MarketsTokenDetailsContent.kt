package com.tangem.features.feed.ui.market.detailed

import android.content.res.Configuration
import androidx.compose.animation.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.components.SpacerH24
import com.tangem.core.ui.components.SpacerH4
import com.tangem.core.ui.components.SpacerW4
import com.tangem.core.ui.components.currency.icon.CoinIcon
import com.tangem.core.ui.components.marketprice.PriceChangeInPercent
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.ds2.segmentedcontrol.TangemSegmentedControl
import com.tangem.core.ui.event.EventEffect
import com.tangem.core.ui.event.StateEvent
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.dropWhenNoRoom
import com.tangem.core.ui.extensions.resolveAnnotatedReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.res.LocalHazeState
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.MarketsTestTags
import com.tangem.domain.markets.PriceChangeInterval
import com.tangem.features.feed.ui.market.detailed.components.*
import com.tangem.features.feed.ui.market.detailed.preview.MarketsTokenDetailsPreview
import com.tangem.features.feed.ui.market.detailed.state.ExchangesBottomSheetContent
import com.tangem.features.feed.ui.market.detailed.state.InfoBottomSheetContent
import com.tangem.features.feed.ui.market.detailed.state.MarketsTokenDetailsUM
import com.tangem.features.feed.ui.market.detailed.state.SecurityScoreBottomSheetContent
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.distinctUntilChanged
import com.tangem.core.ui.R as CoreUiR

private val FloatingBlockMinRoom = 8.dp

private const val PRICE_BLOCK_KEY = "header"

@Suppress("LongParameterList")
@Composable
internal fun MarketsTokenDetailsContent(
    contentPadding: PaddingValues,
    state: MarketsTokenDetailsUM,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    portfolioFloatingBlock: @Composable ((Modifier) -> Unit)?,
    marketingBanner: @Composable (Modifier) -> Unit,
    tokenSummaryBlock: @Composable ((Modifier) -> Unit)? = null,
) {
    Content(
        contentPadding = contentPadding,
        modifier = modifier,
        backgroundColor = backgroundColor,
        state = state,
        portfolioFloatingBlock = portfolioFloatingBlock,
        marketingBanner = marketingBanner,
        tokenSummaryBlock = tokenSummaryBlock,
    )

    when (state.bottomSheetConfig.content) {
        is InfoBottomSheetContent -> InfoBottomSheet(config = state.bottomSheetConfig)
        is SecurityScoreBottomSheetContent -> SecurityScoreBottomSheet(config = state.bottomSheetConfig)
        is ExchangesBottomSheetContent -> ExchangesBottomSheet(config = state.bottomSheetConfig)
    }
}

@Suppress("LongParameterList", "LongMethod")
@Composable
private fun Content(
    contentPadding: PaddingValues,
    state: MarketsTokenDetailsUM,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    portfolioFloatingBlock: @Composable ((Modifier) -> Unit)?,
    marketingBanner: @Composable (Modifier) -> Unit,
    tokenSummaryBlock: @Composable ((Modifier) -> Unit)? = null,
) {
    val density = LocalDensity.current
    val bottomBarHeight = with(density) { WindowInsets.systemBars.getBottom(this).toDp() }
    val lazyListState = rememberLazyListState()
    ShowPriceSubtitleEffect(
        lazyListState = lazyListState,
        pinnedHeaderHeightPx = with(density) { contentPadding.calculateTopPadding().roundToPx() },
        onShouldShowPriceSubtitleChange = state.onShouldShowPriceSubtitleChange,
    )
    EventEffect(state.scrollToSection) { targetKey ->
        val targetIndex = lazyListState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.key == targetKey }?.index
        if (targetIndex != null) {
            lazyListState.animateScrollToItem(targetIndex)
        }
    }
    var bottomSpacing by remember { mutableStateOf(0.dp) }
    val detailsHazeState = rememberDetailsHazeState()

    Box(
        modifier
            .drawBehind { drawRect(backgroundColor) }
            .fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .drawBehind { drawRect(backgroundColor) }
                .hazeSourceTangem(state = detailsHazeState),
        ) {
            SpacerH4()

            LazyColumn(
                state = lazyListState,
                contentPadding = PaddingValues(bottom = bottomBarHeight, top = contentPadding.calculateTopPadding()),
                modifier = Modifier.testTag(MarketsTestTags.TOKEN_DETAILS_CONTENT),
            ) {
                item(PRICE_BLOCK_KEY) {
                    Header(state = state)
                }
                item {
                    SpacerH(12.dp)
                }
                item("intervalSelector") {
                    IntervalSelector(
                        trendInterval = state.selectedInterval,
                        onIntervalClick = state.onSelectedIntervalChange,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .fillMaxWidth(),
                    )
                }
                item {
                    SpacerH(12.dp)
                }
                item("chart") {
                    MarketTokenDetailsChart(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = backgroundColor,
                        state = state.chartState,
                    )
                }
                item { SpacerH24() }

                tokenMarketDetailsBody(
                    regionRestriction = state.regionRestriction,
                    state = state.body,
                    relatedNews = state.relatedNews,
                    marketingBanner = marketingBanner,
                    tokenSummaryBlock = tokenSummaryBlock,
                )

                item { SpacerH(bottomSpacing) }
            }
        }

        if (portfolioFloatingBlock != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = contentPadding.calculateTopPadding()),
            ) {
                CompositionLocalProvider(LocalHazeState provides detailsHazeState) {
                    portfolioFloatingBlock(
                        Modifier
                            .dropWhenNoRoom(minRoom = FloatingBlockMinRoom)
                            .onSizeChanged { size ->
                                bottomSpacing = if (size.height > 0) {
                                    with(density) { size.height.toDp() }
                                } else {
                                    0.dp
                                }
                            }
                            .align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberDetailsHazeState(): HazeState {
    val outerHazeState = LocalHazeState.current
    val detailsHazeState = rememberHazeState()
    SideEffect { detailsHazeState.blurEnabled = outerHazeState.blurEnabled }
    return detailsHazeState
}

@Composable
private fun Header(state: MarketsTokenDetailsUM) {
    Row(
        modifier = Modifier
            .padding(16.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    modifier = Modifier.weight(weight = 1f, fill = false),
                    text = state.tokenName,
                    style = TangemTheme.typography3.body.medium,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                    color = TangemTheme.colors3.text.primary,
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = TangemTheme.typography3.caption.medium.fontSize,
                        maxFontSize = TangemTheme.typography3.body.medium.fontSize,
                    ),
                )
                Text(
                    maxLines = 1,
                    text = state.symbol,
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.secondary,
                )
            }
            SpacerH(4.dp)
            TokenPriceText(
                priceAnnotated = state.priceAnnotated,
                triggerPriceChange = state.triggerPriceChange,
            )
            SpacerH(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = state.dateTimeText.resolveReference(),
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.primary,
                )
                if (state.priceChangePercentText != null) {
                    PriceChangeInPercent(
                        valueInPercent = state.priceChangePercentText,
                        type = state.priceChangeType,
                        textStyle = TangemTheme.typography3.caption.medium,
                    )
                }
            }
        }
        SpacerW4()
        CoinIcon(
            modifier = Modifier.requiredSize(70.dp),
            url = state.iconUrl,
            alpha = 1f,
            colorFilter = null,
            fallbackResId = CoreUiR.drawable.ic_custom_token_44,
        )
    }
}

@Composable
private fun TokenPriceText(
    priceAnnotated: TextReference,
    triggerPriceChange: StateEvent<PriceChangeType>,
    modifier: Modifier = Modifier,
) {
    val growColor = TangemTheme.colors3.icon.accent.blue
    val fallColor = TangemTheme.colors3.icon.accent.red
    val generalColor = TangemTheme.colors3.text.primary

    val color = remember(generalColor) { Animatable(generalColor) }

    EventEffect(triggerPriceChange) { priceChangeType ->
        val nextColor = when (priceChangeType) {
            PriceChangeType.UP,
            -> growColor
            PriceChangeType.DOWN -> fallColor
            PriceChangeType.NEUTRAL -> return@EventEffect
        }

        color.animateTo(nextColor, snap())
        color.animateTo(generalColor, tween(durationMillis = 500))
    }

    Text(
        text = priceAnnotated.resolveAnnotatedReference(),
        modifier = modifier,
        color = color.value,
        autoSize = TextAutoSize.StepBased(maxFontSize = TangemTheme.typography3.display.medium.fontSize),
        maxLines = 1,
        style = TangemTheme.typography3.display.medium,
    )
}

@Composable
private fun IntervalSelector(
    trendInterval: PriceChangeInterval,
    onIntervalClick: (PriceChangeInterval) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember(trendInterval, onIntervalClick) {
        PriceChangeInterval.entries.map { interval ->
            TangemSegmentedControl.Item(
                id = interval.name,
                label = interval.getText(),
                isSelected = interval == trendInterval,
                onClick = { onIntervalClick(interval) },
            )
        }.toImmutableList()
    }

    TangemSegmentedControl(items = items, modifier = modifier)
}

@Composable
private fun ShowPriceSubtitleEffect(
    lazyListState: LazyListState,
    pinnedHeaderHeightPx: Int,
    onShouldShowPriceSubtitleChange: (Boolean) -> Unit,
) {
    val showPriceSubtitleFlow = remember(lazyListState, pinnedHeaderHeightPx) {
        snapshotFlow { lazyListState.isPriceBlockCovered(pinnedHeaderHeightPx) }
            .distinctUntilChanged()
    }
    LaunchedEffect(showPriceSubtitleFlow) {
        showPriceSubtitleFlow.collect { isVisible ->
            onShouldShowPriceSubtitleChange(isVisible)
        }
    }
}

private fun LazyListState.isPriceBlockCovered(pinnedHeaderHeightPx: Int): Boolean {
    val visibleItems = layoutInfo.visibleItemsInfo
    val priceBlock = visibleItems.firstOrNull { it.key == PRICE_BLOCK_KEY }

    return if (priceBlock != null) {
        priceBlock.offset + priceBlock.size <= pinnedHeaderHeightPx
    } else {
        visibleItems.isNotEmpty() && firstVisibleItemIndex > 0
    }
}

fun PriceChangeInterval.getText(): TextReference {
    return when (this) {
        PriceChangeInterval.H24 -> resourceReference(R.string.markets_selector_interval_24h_title)
        PriceChangeInterval.WEEK -> resourceReference(R.string.markets_selector_interval_7d_title)
        PriceChangeInterval.MONTH -> resourceReference(R.string.markets_selector_interval_1m_title)
        PriceChangeInterval.MONTH3 -> resourceReference(R.string.markets_selector_interval_3m_title)
        PriceChangeInterval.MONTH6 -> resourceReference(R.string.markets_selector_interval_6m_title)
        PriceChangeInterval.YEAR -> resourceReference(R.string.markets_selector_interval_1y_title)
        PriceChangeInterval.ALL_TIME -> resourceReference(R.string.markets_selector_interval_all_title)
    }
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun MarketsTokenDetailsContent_Preview(
    @PreviewParameter(MarketsTokenDetailsContentPreviewProvider::class) params: MarketsTokenDetailsUM,
) {
    TangemThemePreview {
        MarketsTokenDetailsContent(
            state = params,
            backgroundColor = TangemTheme.colors3.bg.primary,
            portfolioFloatingBlock = null,
            marketingBanner = {},
            contentPadding = PaddingValues(),
        )
    }
}

private class MarketsTokenDetailsContentPreviewProvider : PreviewParameterProvider<MarketsTokenDetailsUM> {
    override val values: Sequence<MarketsTokenDetailsUM>
        get() = sequenceOf(
            MarketsTokenDetailsPreview.loadingState,
            MarketsTokenDetailsPreview.contentState,
        )
}
// endregion