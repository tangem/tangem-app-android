package com.tangem.feature.tester.presentation.deeplinks.ui

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachIndexed
import com.tangem.core.ui.components.OutlineTextField
import com.tangem.core.ui.components.SecondaryButton
import com.tangem.core.ui.components.appbar.AppBarWithBackButton
import com.tangem.core.ui.components.divider.DividerWithPadding
import com.tangem.core.ui.ds2.search.TangemSearch
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.feature.tester.impl.R
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM.DeepLinkGroupUM
import com.tangem.feature.tester.presentation.deeplinks.state.TesterDeepLinksUM.DeepLinkItemUM
import kotlinx.collections.immutable.persistentListOf

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TesterDeepLinksScreen(state: TesterDeepLinksUM) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(TangemTheme.colors3.bg.primary),
    ) {
        stickyHeader {
            Column(modifier = Modifier.background(TangemTheme.colors3.bg.primary)) {
                AppBarWithBackButton(
                    onBackClick = state.onBackClick,
                    text = stringResourceSafe(id = R.string.deep_links),
                    containerColor = TangemTheme.colors3.bg.primary,
                )
                LinkBlock(state = state, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                TangemSearch(
                    state = state.searchBar,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        emptySearch(groups = state.groups, searchBar = state.searchBar)

        deepLinkGroups(groups = state.groups, selectedKey = state.selected?.key)
    }
}

@Composable
private fun LinkBlock(state: TesterDeepLinksUM, modifier: Modifier = Modifier) {
    val selected = state.selected
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.secondary)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlineTextField(
            value = state.link,
            onValueChange = state.onLinkChange,
            label = selected?.key ?: "Pick a link below or type any URI",
            modifier = Modifier.fillMaxWidth(),
        )
        if (selected != null) Badges(item = selected)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val hasLink = state.link.text.isNotBlank()
            SecondaryButton(
                text = "Open",
                onClick = state.onOpenClick,
                enabled = hasLink && selected?.canOpen != false,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = "Push",
                onClick = state.onPushClick,
                enabled = hasLink && selected?.canPush != false,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = "Copy",
                onClick = state.onCopyClick,
                enabled = hasLink,
                modifier = Modifier.weight(1f),
            )
        }
        Text(text = HINT, style = TangemTheme.typography.caption2, color = TangemTheme.colors3.text.secondary)
    }
}

private fun LazyListScope.emptySearch(groups: List<DeepLinkGroupUM>, searchBar: TangemSearch.State) {
    if (groups.isEmpty() && searchBar.query.isNotBlank()) {
        item(key = "nothing_found", contentType = "nothing_found") {
            Text(
                text = "No deep links found",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography.body2,
            )
        }
    }
}

private fun LazyListScope.deepLinkGroups(groups: List<DeepLinkGroupUM>, selectedKey: String?) {
    groups.fastForEachIndexed { index, group ->
        if (index != 0) {
            item(key = "divider_${group.title}", contentType = "group_divider") {
                DividerWithPadding(horizontal = 16.dp, vertical = 8.dp)
            }
        }

        item(key = "header_${group.title}", contentType = "group_header") {
            GroupHeader(title = group.title)
        }

        items(items = group.items, key = DeepLinkItemUM::key, contentType = { "deep_link_item" }) { item ->
            DeepLinkItem(item = item, isSelected = item.key == selectedKey)
        }
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        text = title,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        color = TangemTheme.colors3.text.primary,
        style = TangemTheme.typography.h3,
    )
}

@Composable
private fun DeepLinkItem(item: DeepLinkItemUM, isSelected: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = item.onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(
            text = item.key,
            color = if (isSelected) TangemTheme.colors3.text.accent.blue else TangemTheme.colors3.text.primary,
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            style = TangemTheme.typography.body2,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.sampleLink,
                color = TangemTheme.colors3.text.secondary,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = TangemTheme.typography.caption2,
                modifier = Modifier.weight(1f, fill = false),
            )
            Badges(item = item)
        }
    }
}

@Composable
private fun Badges(item: DeepLinkItemUM) {
    val badges = buildList {
        if (!item.hasPreset) add("No preset")
        if (!item.isEnabled) add("Disabled")
        if (!item.canOpen) add("Push only")
        if (!item.canPush) add("Push blocked")
    }
    if (badges.isEmpty()) return

    Text(
        text = badges.joinToString(separator = " · "),
        color = TangemTheme.colors3.text.accent.red,
        maxLines = 1,
        style = TangemTheme.typography.caption2,
    )
}

private const val HINT = "Open sends the link to the app as an external intent, so it waits for an unlocked wallet " +
    "and a ready root screen, like a real link. Push shows a notification with the link; tap it to follow the push " +
    "path. Upper-case values (INVITE_ID, PROMO123, …) need real data."

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PreviewTesterDeepLinksScreen() {
    val token = previewItem(key = "tangem://token", sampleLink = "tangem://token?network_id=ethereum")
    TangemThemePreview {
        TesterDeepLinksScreen(
            state = TesterDeepLinksUM(
                searchBar = TangemSearch.State(
                    placeholderText = stringReference(value = "Search"),
                    query = "",
                    onQueryChange = {},
                    isActive = false,
                    onActiveChange = {},
                ),
                selected = token,
                groups = persistentListOf(
                    DeepLinkGroupUM(
                        title = "tangem://",
                        items = persistentListOf(
                            token,
                            previewItem(
                                key = "tangem://pay-app-main",
                                sampleLink = "tangem://pay-app-main",
                                canOpen = false,
                            ),
                            previewItem(
                                key = "tangem://predictions",
                                sampleLink = "tangem://predictions",
                                isEnabled = false,
                            ),
                        ),
                    ),
                    DeepLinkGroupUM(
                        title = "https://",
                        items = persistentListOf(
                            previewItem(key = "https://tangem.com/news", sampleLink = "https://tangem.com/news/1-a"),
                        ),
                    ),
                ),
            ),
        )
    }
}

private fun previewItem(key: String, sampleLink: String, canOpen: Boolean = true, isEnabled: Boolean = true) =
    DeepLinkItemUM(
        key = key,
        sampleLink = sampleLink,
        hasPreset = true,
        isEnabled = isEnabled,
        canOpen = canOpen,
        canPush = true,
        onClick = {},
    )