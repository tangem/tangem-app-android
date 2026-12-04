package com.tangem.features.collectibles.impl.machinedetails.ui.components

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.collectibles.impl.common.ui.CollectiblesStatus
import com.tangem.features.collectibles.impl.machinedetails.ui.preview.CollectiblesRecentOpeningsPreviewData
import com.tangem.features.collectibles.impl.machinedetails.ui.state.CollectiblesMachineDetailsUM

@Composable
internal fun CollectiblesRecentOpenings(
    state: CollectiblesMachineDetailsUM.RecentOpeningsUM,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        CollectiblesSectionHeading(title = resourceReference(R.string.collectibles_machine_recent_openings_section))
        Box(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .fillMaxWidth()
                .animateContentSize()
                .clip(RoundedCornerShape(24.dp))
                .background(TangemTheme.colors3.bg.secondary),
        ) {
            when (state) {
                is CollectiblesMachineDetailsUM.RecentOpeningsUM.Hidden -> Unit
                is CollectiblesMachineDetailsUM.RecentOpeningsUM.Loading -> {
                    Column {
                        repeat(SKELETON_ROWS_COUNT) { RecentOpeningRowSkeleton() }
                    }
                    BottomFade()
                }
                is CollectiblesMachineDetailsUM.RecentOpeningsUM.Content -> RecentOpeningsList(items = state.items)
                is CollectiblesMachineDetailsUM.RecentOpeningsUM.Error -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(ROW_HEIGHT * SKELETON_ROWS_COUNT),
                    contentAlignment = Alignment.Center,
                ) {
                    CollectiblesStatus(message = state.message, onReloadClick = state.onReloadClick)
                }
            }
        }
    }
}

@Composable
private fun BoxScope.RecentOpeningsList(items: List<CollectiblesMachineDetailsUM.RecentOpeningUM>) {
    AnimatedContent(
        targetState = items,
        contentKey = { openings -> openings.map(CollectiblesMachineDetailsUM.RecentOpeningUM::id) },
        transitionSpec = {
            val addedOnTop = targetState.indexOfFirst { it.id == initialState.firstOrNull()?.id }
            if (addedOnTop > 0) {
                val rowsCount = targetState.size
                slideInVertically { fullHeight -> -fullHeight * addedOnTop / rowsCount } togetherWith
                    slideOutVertically { fullHeight -> fullHeight * addedOnTop / rowsCount }
            } else {
                fadeIn() togetherWith fadeOut()
            }
        },
        label = "RecentOpeningsList",
    ) { openings ->
        Column {
            openings.forEach { opening -> RecentOpeningRow(state = opening) }
        }
    }
    BottomFade()
}

@Composable
private fun BoxScope.BottomFade() {
    TangemFade(
        position = TangemFade.Position.Bottom,
        backgroundColor = TangemTheme.colors3.bg.secondary,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(24.dp),
    )
}

@Composable
private fun RecentOpeningRow(state: CollectiblesMachineDetailsUM.RecentOpeningUM, modifier: Modifier = Modifier) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        onClick = state.onClick,
        startSlot = { RecentOpeningThumbnail(imageUrl = state.imageUrl) },
        titleSlot = { TangemRowText(text = state.title.resolveReference(), role = TangemRowTextRole.Title) },
        subtitleSlot = { TangemRowText(text = state.owner.resolveReference(), role = TangemRowTextRole.Subtitle) },
        valueSlot = {
            TangemBadge(
                text = state.value.text,
                variant = state.value.variant,
                status = state.value.status,
                size = state.value.size,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        },
        subvalueSlot = {
            TangemRowText(text = state.openedAgo.resolveReference(), role = TangemRowTextRole.Subvalue)
        },
    )
}

@Composable
private fun RecentOpeningRowSkeleton() {
    TangemRow(
        contentLead = TangemRowContentLead.Start,
        startSlot = {
            TangemShimmer(
                modifier = Modifier.size(width = THUMBNAIL_WIDTH, height = THUMBNAIL_HEIGHT),
                radius = IMAGE_RADIUS,
            )
        },
        titleSlot = { TangemShimmer(style = TangemTheme.typography3.body.medium) },
        subtitleSlot = { TangemShimmer(style = TangemTheme.typography3.caption.medium) },
        valueSlot = {
            TangemShimmer(
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .size(width = 40.dp, height = 16.dp),
            )
        },
        subvalueSlot = { TangemShimmer(modifier = Modifier.size(width = 40.dp, height = 16.dp)) },
    )
}

@Composable
private fun RecentOpeningThumbnail(imageUrl: String?) {
    var isLoading by remember(imageUrl) { mutableStateOf(true) }

    Box(
        modifier = Modifier.size(width = THUMBNAIL_WIDTH, height = THUMBNAIL_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            onLoading = { isLoading = true },
            onSuccess = { isLoading = false },
            onError = { isLoading = false },
            modifier = Modifier
                .sizeIn(maxWidth = THUMBNAIL_WIDTH, maxHeight = THUMBNAIL_HEIGHT)
                .clip(IMAGE_SHAPE)
                .then(
                    if (isLoading) {
                        Modifier
                    } else {
                        Modifier.border(width = 0.5.dp, color = TangemTheme.colors3.border.primary, shape = IMAGE_SHAPE)
                    },
                ),
        )
        if (isLoading) {
            TangemShimmer(modifier = Modifier.matchParentSize(), radius = IMAGE_RADIUS)
        }
    }
}

private const val SKELETON_ROWS_COUNT = 5

/** A [TangemRow] with a [THUMBNAIL_HEIGHT] start slot and the default 16dp paddings. */
private val ROW_HEIGHT = 72.dp

// /** Only bounds the nested lazy list inside the scrollable screen; the list itself wraps its rows. */
// private val LIST_MAX_HEIGHT = 1000.dp
private val THUMBNAIL_WIDTH = 24.dp
private val THUMBNAIL_HEIGHT = 40.dp
private val IMAGE_RADIUS = 4.dp
private val IMAGE_SHAPE = RoundedCornerShape(IMAGE_RADIUS)

@Preview(showBackground = true, widthDp = 402)
@Preview(showBackground = true, widthDp = 402, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CollectiblesRecentOpeningsPreview(
    @PreviewParameter(CollectiblesRecentOpeningsProvider::class)
    state: CollectiblesMachineDetailsUM.RecentOpeningsUM,
) {
    TangemThemePreviewRedesign {
        CollectiblesRecentOpenings(
            state = state,
            modifier = Modifier.background(TangemTheme.colors3.bg.primary),
        )
    }
}

private class CollectiblesRecentOpeningsProvider :
    PreviewParameterProvider<CollectiblesMachineDetailsUM.RecentOpeningsUM> {

    override val values = sequenceOf(
        CollectiblesMachineDetailsUM.RecentOpeningsUM.Content(CollectiblesRecentOpeningsPreviewData.recentOpenings),
        CollectiblesMachineDetailsUM.RecentOpeningsUM.Content(CollectiblesRecentOpeningsPreviewData.singleOpening),
        CollectiblesMachineDetailsUM.RecentOpeningsUM.Loading,
        CollectiblesMachineDetailsUM.RecentOpeningsUM.Error(
            message = resourceReference(R.string.collectibles_machine_recent_openings_load_error),
            onReloadClick = {},
        ),
    )
}