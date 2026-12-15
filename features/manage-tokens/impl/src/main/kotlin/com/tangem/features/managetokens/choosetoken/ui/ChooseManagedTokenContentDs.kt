@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.features.managetokens.choosetoken.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.res.R
import com.tangem.core.ui.components.list.InfiniteListHandler
import com.tangem.core.ui.decorations.roundedShapeItemDecoration
import com.tangem.core.ui.ds2.image.TangemIcon
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.messagebanner.CloseButton
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.event.EventEffect
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.ManageTokensScreenTestTags
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_swap_horizontal_20
import com.tangem.core.ui.utils.rememberHideKeyboardNestedScrollConnection
import com.tangem.features.managetokens.choosetoken.entity.ChooseManagedTokenUM
import com.tangem.features.managetokens.choosetoken.model.ChooseManagedTokensNotificationUM
import com.tangem.features.managetokens.entity.item.CurrencyItemUM
import com.tangem.features.managetokens.entity.managetokens.ManageTokensTopBarUM
import com.tangem.features.managetokens.entity.managetokens.ManageTokensUM
import com.tangem.features.managetokens.ui.CurrencyIcon
import com.tangem.features.managetokens.ui.Header
import com.tangem.features.managetokens.ui.LOAD_ITEMS_BUFFER
import com.tangem.features.managetokens.ui.LoadingCurrencyItem
import com.tangem.features.managetokens.ui.NameWithSymbol
import com.tangem.features.managetokens.ui.SearchNothingFound
import com.tangem.features.managetokens.ui.previewManageTokensItems
import com.tangem.features.managetokens.ui.previewSearchBar
import com.tangem.utils.annotations.RemoveWithToggle
import kotlinx.collections.immutable.ImmutableList

private const val NOTIFICATION_KEY = "notification"
private const val NEXT_BATCH_LOADER_KEY = "next_batch_loader"

@Composable
internal fun ChooseManagedTokenContentDs(state: ChooseManagedTokenUM, modifier: Modifier = Modifier) {
    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = { Header(state = state.readContent) },
    ) { contentPadding ->
        Content(
            state = state,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + 8.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun Content(state: ChooseManagedTokenUM, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()
    val readContent = state.readContent

    LazyColumn(
        modifier = modifier.nestedScroll(rememberHideKeyboardNestedScrollConnection()),
        state = listState,
        contentPadding = contentPadding,
    ) {
        state.notificationUM?.let { notification ->
            item(key = NOTIFICATION_KEY) {
                NotificationBanner(
                    notification = notification,
                    modifier = Modifier
                        .animateItem()
                        .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
                )
            }
        }

        tokenItems(items = readContent.items)

        if (readContent.isNextBatchLoading) {
            item(key = NEXT_BATCH_LOADER_KEY) {
                TangemLoader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                        .wrapContentWidth(),
                )
            }
        }
    }

    InfiniteListHandler(
        listState = listState,
        buffer = LOAD_ITEMS_BUFFER,
        onLoadMore = readContent.loadMore,
    )

    EventEffect(event = readContent.scrollToTop) {
        listState.animateScrollToItem(index = 0)
    }
}

@Composable
private fun NotificationBanner(notification: NotificationUM, modifier: Modifier = Modifier) {
    val config = notification.config
    val onCloseClick = config.onCloseClick

    TangemMessageBanner(
        title = config.title ?: config.subtitle,
        description = config.subtitle.takeIf { config.title != null },
        modifier = modifier.fillMaxWidth(),
        slotStart = {
            TangemIcon(
                TangemIconUM.Icon(
                    imageVector = Icons.ic_arrow_swap_horizontal_20,
                    tintReference = { TangemTheme.colors3.icon.accent.blue },
                ),
            )
        },
        slotEnd = onCloseClick?.let { onClick -> { TangemMessageBanner.CloseButton(onClick = onClick) } },
    )
}

private fun LazyListScope.tokenItems(items: ImmutableList<CurrencyItemUM>) {
    itemsIndexed(items = items, key = { _, item -> item.id.value }) { index, item ->
        val cardModifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .roundedShapeItemDecoration(
                currentIndex = index,
                lastIndex = items.lastIndex,
                backgroundColor = TangemTheme.colors3.bg.secondary,
                addDefaultPadding = false,
                radius = 24.dp,
            )

        when (item) {
            is CurrencyItemUM.Basic -> TangemRow(
                modifier = cardModifier.testTag(ManageTokensScreenTestTags.TOKEN_ITEM),
                contentLead = TangemRowContentLead.Start,
                verticalAlignment = TangemRowVerticalAlignment.Center,
                startSlot = { CurrencyIcon(icon = item.icon) },
                titleSlot = { NameWithSymbol(name = item.name, symbol = item.symbol) },
                onClick = item.onExpandClick,
            )
            is CurrencyItemUM.Loading -> LoadingCurrencyItem(modifier = cardModifier)
            is CurrencyItemUM.SearchNothingFound -> SearchNothingFound(modifier = Modifier.fillParentMaxSize())
            is CurrencyItemUM.Custom -> Unit
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_ChooseManagedTokenContentDs() {
    TangemThemePreviewRedesign {
        ChooseManagedTokenContentDs(
            state = ChooseManagedTokenUM(
                notificationUM = ChooseManagedTokensNotificationUM.SendViaSwap(onCloseClick = {}),
                readContent = ManageTokensUM.ReadContent(
                    popBack = {},
                    isInitialBatchLoading = false,
                    isNextBatchLoading = false,
                    items = previewManageTokensItems(),
                    topBar = ManageTokensTopBarUM.ReadContent(
                        title = resourceReference(R.string.common_choose_token),
                        onBackButtonClick = {},
                    ),
                    search = previewSearchBar(),
                    loadMore = { false },
                ),
            ),
        )
    }
}
// endregion