package com.tangem.features.collectibles.impl.activitylog.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.ds2.transactionrow.Shimmer
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.collectibles.impl.activitylog.ui.preview.CollectiblesActivityLogPreviewData
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.features.collectibles.impl.common.ui.CollectiblesStatus
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun CollectiblesActivityLogScreen(state: CollectiblesActivityLogUM, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val content = state.content

    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(
                title = resourceReference(R.string.collectibles_main_menu_activity_log),
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                fadeEnabled = false,
                onClose = state.onCloseClick,
            )
        },
        overlay = { contentPadding ->
            CollectiblesActivityLogPinnedDay(
                items = (content as? ContentUM.Content)?.items,
                listState = listState,
                topBarHeight = contentPadding.calculateTopPadding(),
            )
            TangemFooter(
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier.align(Alignment.BottomCenter),
                content = {},
            )
        },
    ) { contentPadding ->
        when (content) {
            ContentUM.Loading -> ActivityLogSkeleton(contentPadding = contentPadding)
            is ContentUM.Content -> ActivityLogList(
                items = content.items,
                isBalanceHidden = state.isBalanceHidden,
                listState = listState,
                contentPadding = contentPadding,
            )
            is ContentUM.Error -> ActivityLogError(
                onReloadClick = content.onReloadClick,
                contentPadding = contentPadding,
            )
        }
    }
}

@Composable
private fun ActivityLogList(
    items: ImmutableList<ActivityItemUM>,
    isBalanceHidden: Boolean,
    listState: LazyListState,
    contentPadding: PaddingValues,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
    ) {
        items(items = items, key = ActivityItemUM::key, contentType = { item -> item::class }) { item ->
            when (item) {
                is ActivityItemUM.Gap -> Spacer(modifier = Modifier.height(DAY_SPACING))
                is ActivityItemUM.DayHeader -> DayHeading(
                    title = item.title,
                    modifier = Modifier.graphicsLayer {
                        val isUnderBand = listState.isHeadingUnderPinnedBand(
                            key = item.key,
                            barBottomPx = contentPadding.calculateTopPadding().toPx(),
                        )
                        alpha = if (isUnderBand) 0f else 1f
                    },
                )
                is ActivityItemUM.Event -> TangemTransactionRow(state = item.row, isBalanceHidden = isBalanceHidden)
            }
        }
    }
}

@Composable
internal fun DayHeading(title: TextReference, modifier: Modifier = Modifier) {
    Text(
        text = title.resolveReference(),
        color = TangemTheme.colors3.text.secondary,
        style = TangemTheme.typography3.subheading.medium,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun ActivityLogSkeleton(contentPadding: PaddingValues) {
    ProvideTangemShimmer {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .clearAndSetSemantics {},
            contentPadding = contentPadding,
            userScrollEnabled = false,
        ) {
            repeat(SKELETON_DAYS) { dayIndex ->
                item(key = "day:$dayIndex") {
                    DayHeadingSkeleton(topSpacing = if (dayIndex == 0) 0.dp else DAY_SPACING)
                }
                items(count = SKELETON_EVENTS_PER_DAY, key = { "event:$dayIndex:$it" }) {
                    TangemTransactionRow.Shimmer()
                }
            }
        }
    }
}

@Composable
private fun DayHeadingSkeleton(topSpacing: Dp) {
    Box(
        modifier = Modifier
            .padding(top = topSpacing)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        TangemShimmer(
            modifier = Modifier
                .width(96.dp)
                .height(20.dp)
                .padding(vertical = 2.dp),
            radius = 8.dp,
        )
    }
}

@Composable
private fun ActivityLogError(onReloadClick: () -> Unit, contentPadding: PaddingValues) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .height(maxHeight)
                .padding(contentPadding),
            contentAlignment = Alignment.Center,
        ) {
            CollectiblesStatus(
                message = resourceReference(R.string.common_something_went_wrong),
                onReloadClick = onReloadClick,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        }
    }
}

private val DAY_SPACING = 32.dp
private const val SKELETON_DAYS = 2
private const val SKELETON_EVENTS_PER_DAY = 4

/**
 * Whether the heading has entered the band under the top bar, where the pinned day overlay draws it sharp over the
 * frost; the list's own copy is hidden there, or the two would stack into a brighter text.
 */
private fun LazyListState.isHeadingUnderPinnedBand(key: String, barBottomPx: Float): Boolean {
    val isContentUnderFrost = firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset > 0
    if (!isContentUnderFrost) return false
    val info = layoutInfo
    val heading = info.visibleItemsInfo.firstOrNull { item -> item.key == key } ?: return false
    return heading.offset - info.viewportStartOffset < barBottomPx + heading.size
}

@Preview(name = "Light", showBackground = true, widthDp = 390, heightDp = 860)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 390,
    heightDp = 860,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun CollectiblesActivityLogScreenPreview(
    @PreviewParameter(CollectiblesActivityLogStateProvider::class) state: CollectiblesActivityLogUM,
) {
    TangemThemePreviewRedesign {
        CollectiblesActivityLogScreen(state = state)
    }
}

private class CollectiblesActivityLogStateProvider : PreviewParameterProvider<CollectiblesActivityLogUM> {
    override val values = sequenceOf(
        CollectiblesActivityLogPreviewData.content,
        CollectiblesActivityLogPreviewData.balanceHidden,
        CollectiblesActivityLogPreviewData.loading,
        CollectiblesActivityLogPreviewData.error,
    )
}