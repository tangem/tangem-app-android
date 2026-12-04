@file:RemoveWithToggle(
    toggleName = "AND_19354_NETWORKS_RANKING_REDESIGN_ENABLED",
    description = "Rename over the old file",
)

package com.tangem.features.managetokens.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.list.InfiniteListHandler
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.event.EventEffect
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_logo_tangem_20
import com.tangem.core.ui.utils.rememberHideKeyboardNestedScrollConnection
import com.tangem.features.managetokens.entity.managetokens.OnboardingManageTokensUM
import com.tangem.features.managetokens.entity.managetokens.OnboardingManageTokensUM.ActionButtonConfig
import com.tangem.features.managetokens.entity.managetokens.toTangemSearchState
import com.tangem.features.managetokens.impl.R
import com.tangem.utils.annotations.RemoveWithToggle

private const val NEXT_BATCH_LOADER_KEY = "next_batch_loader"

@Composable
internal fun OnboardingManageTokensContentDs(state: OnboardingManageTokensUM, modifier: Modifier = Modifier) {
    var footerHeightPx by remember { mutableIntStateOf(0) }
    val footerHeight = with(LocalDensity.current) { footerHeightPx.toDp() }

    TangemTopBarScaffold(
        modifier = modifier,
        containerColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemSearch(
                state = state.search.toTangemSearchState(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            )
        },
        overlay = {
            Footer(
                config = state.actionButtonConfig,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.ime)
                    .onSizeChanged { size -> footerHeightPx = size.height },
            )
        },
    ) { contentPadding ->
        Content(
            state = state,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = maxOf(footerHeight, contentPadding.calculateBottomPadding()) + 8.dp,
            ),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun Content(state: OnboardingManageTokensUM, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val listState = rememberLazyListState()

    LazyColumn(
        modifier = modifier.nestedScroll(rememberHideKeyboardNestedScrollConnection()),
        state = listState,
        contentPadding = contentPadding,
    ) {
        currencyItems(items = state.items, isEditable = true)

        if (state.isNextBatchLoading) {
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
        onLoadMore = state.loadMore,
    )

    EventEffect(event = state.scrollToTop) {
        listState.animateScrollToItem(index = 0)
    }
}

@Composable
private fun Footer(config: ActionButtonConfig, modifier: Modifier = Modifier) {
    TangemFooter(
        modifier = modifier,
        fadeVariant = TangemFade.Variant.Soft,
    ) {
        when (config) {
            is ActionButtonConfig.Continue -> TangemButton(
                modifier = Modifier.fillMaxWidth(),
                text = resourceReference(R.string.common_continue),
                isLoading = config.shouldShowProgress,
                isEnabled = !config.shouldShowProgress,
                iconEnd = TangemIconUM.Icon(Icons.ic_logo_tangem_20).takeIf { config.shouldShowTangemIcon },
                onClick = config.onClick,
                size = TangemButton.Size.X12,
            )
            is ActionButtonConfig.Later -> TangemButton(
                modifier = Modifier.fillMaxWidth(),
                variant = TangemButton.Variant.Secondary,
                text = resourceReference(R.string.common_later),
                isLoading = config.shouldShowProgress,
                isEnabled = !config.shouldShowProgress,
                onClick = config.onClick,
                size = TangemButton.Size.X12,
            )
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Preview(showBackground = true, widthDp = 360, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_OnboardingManageTokensContentDs(
    @PreviewParameter(ActionButtonConfigProvider::class) actionButtonConfig: ActionButtonConfig,
) {
    TangemThemePreviewRedesign {
        OnboardingManageTokensContentDs(
            state = OnboardingManageTokensUM(
                onBack = {},
                isInitialBatchLoading = false,
                isNextBatchLoading = false,
                items = previewManageTokensItems(),
                loadMore = { false },
                search = previewSearchBar(),
                actionButtonConfig = actionButtonConfig,
            ),
        )
    }
}

private class ActionButtonConfigProvider : CollectionPreviewParameterProvider<ActionButtonConfig>(
    collection = listOf(
        ActionButtonConfig.Continue(onClick = {}, shouldShowTangemIcon = true),
        ActionButtonConfig.Later(onClick = {}),
    ),
)
// endregion