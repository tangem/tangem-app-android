package com.tangem.feature.wallet.presentation.wallet.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.datasource.CollectionPreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.SubcomposeAsyncImage
import com.tangem.core.res.R
import com.tangem.core.ui.components.RectangleShimmer
import com.tangem.core.ui.components.TextShimmer
import com.tangem.core.ui.components.text.applyBladeBrush
import com.tangem.core.ui.ds.row.TangemRowContainer
import com.tangem.core.ui.ds.row.TangemRowLayoutId
import com.tangem.core.ui.extensions.clickableSingle
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.MainScreenTestTags
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletNFTItemUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletNFTItemUM.Content.CollectionPreview
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun WalletNFTItem2(state: WalletNFTItemUM, modifier: Modifier = Modifier) {
    val nftModifier = modifier
        .clip(RoundedCornerShape(18.dp))
        .background(TangemTheme.colors3.bg.secondary)
        .testTag(MainScreenTestTags.NFT_BLOCK)
    when (state) {
        is WalletNFTItemUM.Hidden -> Unit
        is WalletNFTItemUM.Empty -> WalletNFTItemEmpty(
            modifier = nftModifier,
            onClick = state.onItemClick,
        )
        is WalletNFTItemUM.Failed -> WalletNFTItemFailed(modifier = nftModifier)
        is WalletNFTItemUM.Loading -> WalletNFTItemLoading(modifier = nftModifier)

        is WalletNFTItemUM.Content -> WalletNFTItemContent(
            state = state,
            onClick = state.onItemClick,
            modifier = nftModifier,
        )
    }
}

@Composable
private fun WalletNFTItemEmpty(onClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemRowContainer(
        modifier = modifier.clickableSingle(
            onClick = onClick,
        ),
    ) {
        Image(
            painter = painterResource(CoreUiR.drawable.img_nft_empty_collection),
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .layoutId(TangemRowLayoutId.HEAD),
        )
        Text(
            text = stringResourceSafe(R.string.nft_wallet_title),
            style = TangemTheme.typography3.body.medium,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_TOP)
                .padding(start = 8.dp),
        )
        Text(
            text = stringResourceSafe(R.string.nft_wallet_receive_nft),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_BOTTOM)
                .padding(start = 8.dp),
        )
        Icon(
            imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_chevron_small_right_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.layoutId(TangemRowLayoutId.TAIL),
        )
    }
}

@Composable
private fun WalletNFTItemContent(state: WalletNFTItemUM.Content, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TangemRowContainer(
        modifier = modifier.clickableSingle(
            onClick = onClick,
        ),
    ) {
        Box(modifier = Modifier.layoutId(TangemRowLayoutId.HEAD)) {
            CollectionsPreviews(
                previews = state.previews,
            )
        }
        Text(
            text = stringResourceSafe(R.string.nft_wallet_title),
            style = TangemTheme.typography3.body.medium.applyBladeBrush(
                isEnabled = state.isFlickering,
                textColor = TangemTheme.colors3.text.primary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_TOP)
                .padding(horizontal = 8.dp),
        )
        Text(
            text = stringResourceSafe(
                id = R.string.nft_wallet_count,
                state.allAssetsCount,
                state.collectionsCount,
            ),
            style = TangemTheme.typography3.caption.medium.applyBladeBrush(
                isEnabled = state.isFlickering,
                textColor = TangemTheme.colors3.text.secondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_BOTTOM)
                .padding(horizontal = 8.dp),
        )
        Icon(
            imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_chevron_small_right_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.layoutId(TangemRowLayoutId.TAIL),
        )
    }
}

@Composable
private fun WalletNFTItemFailed(modifier: Modifier = Modifier) {
    TangemRowContainer(
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .layoutId(TangemRowLayoutId.HEAD)
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(TangemTheme.colors3.bg.transparent.secondary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                modifier = Modifier.size(20.dp),
                painter = painterResource(CoreUiR.drawable.ic_error_sync_24),
                tint = TangemTheme.colors3.icon.secondary,
                contentDescription = null,
            )
        }
        Text(
            text = stringResourceSafe(R.string.nft_wallet_title),
            style = TangemTheme.typography3.body.medium,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_TOP)
                .padding(start = 8.dp),
        )
        Text(
            text = stringResourceSafe(R.string.nft_wallet_unable_to_load),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_BOTTOM)
                .padding(start = 8.dp),
        )
    }
}

@Composable
private fun WalletNFTItemLoading(modifier: Modifier = Modifier) {
    TangemRowContainer(
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(TangemTheme.colors3.bg.transparent.secondary)
                .layoutId(TangemRowLayoutId.HEAD),
        )
        TextShimmer(
            style = TangemTheme.typography3.body.medium,
            radius = 100.dp,

            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_TOP)
                .padding(start = 8.dp)
                .width(110.dp),
        )
        TextShimmer(
            style = TangemTheme.typography3.caption.medium,
            radius = 100.dp,
            modifier = Modifier
                .layoutId(TangemRowLayoutId.START_BOTTOM)
                .padding(start = 8.dp)
                .width(80.dp),
        )
    }
}

@Composable
@Suppress("MagicNumber", "ReusedModifierInstance")
private fun BoxScope.CollectionsPreviews(previews: ImmutableList<CollectionPreview>, modifier: Modifier = Modifier) {
    val modifiers = when (previews.size) {
        1 -> previews1Modifiers()
        2 -> previews2Modifiers()
        3 -> previews3Modifiers()
        else -> previews4Modifiers()
    }
    Box(
        modifier = modifier
            .size(40.dp),
    ) {
        previews.take(modifiers.size).forEachIndexed { index, s ->
            val previewModifier = modifiers[index]
            when (s) {
                is CollectionPreview.Image -> {
                    SubcomposeAsyncImage(
                        modifier = previewModifier,
                        model = s.url,
                        loading = {
                            RectangleShimmer()
                        },
                        error = {
                            Box(
                                modifier = previewModifier.background(TangemTheme.colors3.bg.primary),
                            )
                        },
                        contentDescription = null,
                    )
                }
                is CollectionPreview.More -> {
                    Icon(
                        modifier = previewModifier.background(TangemTheme.colors3.bg.primary),
                        imageVector = ImageVector.vectorResource(CoreUiR.drawable.ic_nft_preview_more_16),
                        tint = TangemTheme.colors3.text.secondary,
                        contentDescription = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun previews1Modifiers(): List<Modifier> = listOf(
    Modifier
        .size(40.dp)
        .clip(RoundedCornerShape(12.dp)),
)

@Composable
private fun BoxScope.previews2Modifiers(): List<Modifier> = listOf(
    Modifier
        .padding(start = 2.dp, top = 2.dp)
        .size(24.dp)
        .clip(RoundedCornerShape(8.dp))
        .align(Alignment.TopStart),
    Modifier
        .zIndex(1f)
        .padding(2.dp)
        .clip(RoundedCornerShape(topStart = 10.dp))
        .background(TangemTheme.colors3.bg.secondary)
        .padding(start = 2.dp, top = 2.dp)
        .size(24.dp)
        .clip(RoundedCornerShape(8.dp))
        .align(Alignment.BottomEnd),
)

@Composable
private fun BoxScope.previews3Modifiers(): List<Modifier> = listOf(
    Modifier
        .padding(start = 3.dp, top = 3.dp)
        .size(17.8.dp)
        .clip(RoundedCornerShape(6.dp))
        .align(Alignment.TopStart),
    Modifier
        .zIndex(1f)
        .padding(top = 10.dp, end = 1.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(TangemTheme.colors3.bg.secondary)
        .padding(2.dp)
        .size(18.dp)
        .clip(RoundedCornerShape(6.dp))
        .align(Alignment.TopEnd),
    Modifier
        .padding(start = 9.dp, top = 2.dp)
        .size(14.dp)
        .clip(RoundedCornerShape(4.dp))
        .align(Alignment.BottomStart),
)

@Composable
private fun BoxScope.previews4Modifiers(): List<Modifier> = listOf(
    Modifier
        .clip(RoundedCornerShape(6.dp))
        .size(18.dp)
        .align(Alignment.TopStart),
    Modifier
        .clip(RoundedCornerShape(6.dp))
        .size(18.dp)
        .align(Alignment.TopEnd),
    Modifier
        .clip(RoundedCornerShape(6.dp))
        .size(18.dp)
        .align(Alignment.BottomStart),
    Modifier
        .clip(RoundedCornerShape(6.dp))
        .size(18.dp)
        .align(Alignment.BottomEnd),
)

@Preview(widthDp = 360)
@Preview(widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_WalletNFTItem(@PreviewParameter(WalletNFTItemProvider2::class) state: WalletNFTItemUM) {
    TangemThemePreviewRedesign {
        WalletNFTItem2(
            state = state,
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary),
        )
    }
}

private class WalletNFTItemProvider2 : CollectionPreviewParameterProvider<WalletNFTItemUM>(
    collection = listOf(
        WalletNFTItemUM.Empty(
            onItemClick = { },
        ),
        WalletNFTItemUM.Loading,
        WalletNFTItemUM.Failed,
        WalletNFTItemUM.Content(
            previews = persistentListOf(
                CollectionPreview.Image("img1"),
            ),
            allAssetsCount = 125,
            collectionsCount = 11,
            noCollectionAssetsCount = 0,
            isFlickering = true,
            onItemClick = { },
        ),
        WalletNFTItemUM.Content(
            previews = persistentListOf(
                CollectionPreview.Image("img1"),
                CollectionPreview.Image("img2"),
            ),
            allAssetsCount = 125,
            collectionsCount = 11,
            noCollectionAssetsCount = 0,
            isFlickering = false,
            onItemClick = { },
        ),
        WalletNFTItemUM.Content(
            previews = persistentListOf(
                CollectionPreview.Image("img1"),
                CollectionPreview.Image("img2"),
                CollectionPreview.Image("img3"),
            ),
            allAssetsCount = 125,
            collectionsCount = 11,
            noCollectionAssetsCount = 0,
            isFlickering = false,
            onItemClick = { },
        ),
        WalletNFTItemUM.Content(
            previews = persistentListOf(
                CollectionPreview.Image("img1"),
                CollectionPreview.Image("img2"),
                CollectionPreview.Image("img3"),
                CollectionPreview.Image("img4"),
            ),
            allAssetsCount = 125,
            collectionsCount = 11,
            noCollectionAssetsCount = 0,
            isFlickering = false,
            onItemClick = { },
        ),
        WalletNFTItemUM.Content(
            previews = persistentListOf(
                CollectionPreview.Image("img1"),
                CollectionPreview.Image("img2"),
                CollectionPreview.Image("img3"),
                CollectionPreview.More,
            ),
            allAssetsCount = 125,
            collectionsCount = 11,
            isFlickering = true,
            noCollectionAssetsCount = 0,
            onItemClick = { },
        ),
    ),
)