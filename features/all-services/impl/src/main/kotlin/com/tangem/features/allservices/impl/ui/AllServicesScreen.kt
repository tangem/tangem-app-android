package com.tangem.features.allservices.impl.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.ui.ds2.button.Close
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.scaffold.TangemTopBarScaffold
import com.tangem.core.ui.ds2.topnavigation.TangemTopNavigation
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.AllServicesTestTags
import com.tangem.features.allservices.api.AllServicesCategory
import com.tangem.features.allservices.impl.entries.AllServicesEntry
import com.tangem.features.allservices.impl.entries.AllServicesSection
import com.tangem.features.allservices.impl.ui.state.AllServicesUM

@Composable
internal fun AllServicesScreen(
    state: AllServicesUM,
    sections: List<AllServicesSection>,
    onAddWalletClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemTopBarScaffold(
        modifier = modifier.testTag(AllServicesTestTags.SCREEN),
        // the app draws the blurred screen All Services was opened from behind it
        containerColor = Color.Transparent,
        rootBackgroundColor = TangemTheme.colors3.bg.primary,
        topBar = {
            TangemTopNavigation(
                contentAlign = TangemTopNavigation.ContentAlign.Center,
                // the haze would sample only the transparent list and tint over the blurred backdrop
                blurBackground = false,
                endButton = {
                    TangemButton.Close(onClick = state.onCloseClick)
                },
            )
        },
        content = { contentPadding ->
            // Collected here rather than in a host flow: a StateFlow's current value is read on the very
            // first frame, so a row appears or disappears with no intermediate empty state.
            val visibleSections = sections.mapNotNull { section ->
                val visibleEntries = section.entries.filter { entry ->
                    val isVisible by entry.isVisible.collectAsStateWithLifecycle()
                    isVisible
                }
                visibleEntries.takeIf { it.isNotEmpty() }?.let { section to it }
            }

            val listState = rememberLazyListState()
            ScrollToSection(state = state, visibleSections = visibleSections, listState = listState)

            LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
                item(key = "header", contentType = "header") {
                    AllServicesHeader(onAddWalletClick = onAddWalletClick, onBuyTangemClick = state.onBuyTangemClick)
                }
                visibleSections.forEach { (section, entries) -> section(section, entries) }
            }
        },
    )
}

/**
 * Waits for the requested section to become visible: its entries may still be deciding their visibility on the first
 * frame. A section that never shows leaves the catalog at the top.
 */
@Composable
private fun ScrollToSection(
    state: AllServicesUM,
    visibleSections: List<Pair<AllServicesSection, List<AllServicesEntry>>>,
    listState: LazyListState,
) {
    val target = state.scrollTo ?: return
    val index = sectionStartIndex(visibleSections = visibleSections, target = target) ?: return

    LaunchedEffect(target, index) {
        listState.animateScrollToItem(index)
        state.onScrolled()
    }
}

private fun sectionStartIndex(
    visibleSections: List<Pair<AllServicesSection, List<AllServicesEntry>>>,
    target: AllServicesCategory,
): Int? {
    var index = HEADER_ITEMS_COUNT
    visibleSections.forEach { (section, entries) ->
        if (section.category == target) return index
        index += entries.size + if (section.title != null) 1 else 0
    }
    return null
}

private const val HEADER_ITEMS_COUNT = 1

private fun LazyListScope.section(section: AllServicesSection, entries: List<AllServicesEntry>) {
    section.title?.let { title ->
        item(key = section.key, contentType = "section_title") {
            Text(
                text = title.resolveReference(),
                style = TangemTheme.typography3.heading.small,
                color = TangemTheme.colors3.text.primary,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)
                    .testTag(AllServicesTestTags.sectionTitle(section.key)),
            )
        }
    }
    items(items = entries, key = AllServicesEntry::key, contentType = { "entry" }) { entry ->
        entry.Content(modifier = Modifier.testTag(AllServicesTestTags.entry(entry.key)))
    }
}