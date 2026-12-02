package com.tangem.features.collectibles.impl.common.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.clickableSingle
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign

/** The slab's frame in the design (Figma `2919:60250`): 179 × 228 dp. */
internal const val COLLECTIBLES_NFT_TILE_ASPECT_RATIO = 179f / 228f

private val SLAB_RADIUS = 20.dp
private val SLAB_SHAPE = RoundedCornerShape(SLAB_RADIUS)

/**
 * A graded card in a grid: the slab with the grade in its corner, the card name and a second line under it.
 * The prize pool and the inventory draw the same tile; the inventory adds its buyback timer as [endBadge].
 */
@Suppress("LongParameterList")
@Composable
internal fun CollectiblesNftTile(
    imageUrl: String?,
    grade: TextReference?,
    title: TextReference,
    subtitle: TextReference,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    endBadge: TextReference? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = SLAB_RADIUS, topEnd = SLAB_RADIUS))
            .clickableSingle(onClick = onClick),
    ) {
        CardSlab(imageUrl = imageUrl, grade = grade, endBadge = endBadge)
        SpacerH(8.dp)
        Text(
            text = title.resolveReference(),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        SpacerH(2.dp)
        Text(
            text = subtitle.resolveReference(),
            style = TangemTheme.typography3.subheading.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CardSlab(imageUrl: String?, grade: TextReference?, endBadge: TextReference?) {
    var isImageLoading by remember(imageUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio = COLLECTIBLES_NFT_TILE_ASPECT_RATIO)
            .clip(SLAB_SHAPE)
            .background(TangemTheme.colors3.bg.secondary)
            .border(width = 1.dp, color = TangemTheme.colors3.border.primary, shape = SLAB_SHAPE),
    ) {
        CollectiblesPackImage(
            imageUrl = imageUrl,
            glowRadius = 24.dp,
            onLoadingChange = { isImageLoading = it },
            modifier = Modifier
                .matchParentSize()
                .padding(start = 44.dp, end = 44.dp, top = 48.dp, bottom = 24.dp),
        )
        if (isImageLoading) {
            TangemShimmer(modifier = Modifier.matchParentSize(), radius = SLAB_RADIUS)
        }

        if (grade != null || endBadge != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (grade != null) TangemBadge(text = grade, size = TangemBadge.Size.X4)
                Spacer(modifier = Modifier.weight(1f))
                if (endBadge != null) {
                    TangemBadge(text = endBadge, size = TangemBadge.Size.X4, status = TangemBadge.Status.Warning)
                }
            }
        }
    }
}

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CollectiblesNftTilePreview() {
    TangemThemePreviewRedesign {
        Row(modifier = Modifier.padding(16.dp)) {
            CollectiblesNftTile(
                imageUrl = null,
                grade = stringReference("PSA 10"),
                title = stringReference("2021 #4 Charizard"),
                subtitle = stringReference("$4,000"),
                onClick = {},
                modifier = Modifier.width(160.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            CollectiblesNftTile(
                imageUrl = null,
                grade = stringReference("PSA 9"),
                title = stringReference("2016 #276 Full Art/Charizard EX"),
                subtitle = stringReference("$4,000"),
                onClick = {},
                endBadge = stringReference("Expired"),
                modifier = Modifier.width(160.dp),
            )
        }
    }
}