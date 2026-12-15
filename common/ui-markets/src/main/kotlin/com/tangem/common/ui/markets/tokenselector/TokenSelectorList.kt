package com.tangem.common.ui.markets.tokenselector

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.account.getResId
import com.tangem.common.ui.account.getUiColor
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.shtorka.LocalShtorkaSurfaceOpacity
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import kotlinx.collections.immutable.ImmutableList

/**
 * @param walletHeaderHorizontalPadding inset of the wallet-name row. Defaults to the bottom sheet's own
 * inset; a host that already pads its list to the row width passes `0.dp` so the name lines up with the
 * cards below it.
 */
fun LazyListScope.tokenSelectorSectionItems(
    sections: ImmutableList<TokenSelectorSectionUM>,
    walletHeaderHorizontalPadding: Dp? = null,
) {
    tokenSelectorRows(sections, walletHeaderHorizontalPadding).forEach { row ->
        item(key = row.key) { row.content() }
    }
}

/**
 * Non-lazy [tokenSelectorSectionItems] for containers that can't host a lazy list, like the DS3 modal, which sizes
 * itself from the intrinsic height of its content.
 */
@Composable
fun TokenSelectorSectionsColumn(sections: ImmutableList<TokenSelectorSectionUM>, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        tokenSelectorRows(sections = sections, walletHeaderHorizontalPadding = null).forEach { row ->
            key(row.key) { row.content() }
        }
    }
}

private class TokenSelectorRow(val key: String, val content: @Composable () -> Unit)

private fun tokenSelectorRows(
    sections: ImmutableList<TokenSelectorSectionUM>,
    walletHeaderHorizontalPadding: Dp?,
): List<TokenSelectorRow> = buildList {
    sections.forEachIndexed { index, section ->
        when (section) {
            is TokenSelectorSectionUM.WalletHeader -> {
                add(
                    TokenSelectorRow(key = "wallet_${section.walletName}_$index") {
                        WalletHeaderSection(
                            section = section,
                            horizontalPadding = walletHeaderHorizontalPadding ?: 12.dp,
                        )
                    },
                )
            }
            is TokenSelectorSectionUM.TokenGroup -> {
                if (section.items.isEmpty()) return@forEachIndexed

                if (index > 0 && sections[index - 1] is TokenSelectorSectionUM.TokenGroup) {
                    add(TokenSelectorRow(key = "spacer_before_group_$index") { SpacerH(8.dp) })
                }

                val lastIndex = if (section.accountHeader != null) {
                    section.items.size
                } else {
                    section.items.lastIndex.coerceAtLeast(0)
                }

                section.accountHeader?.let { header ->
                    add(
                        TokenSelectorRow(key = "account_header_$index") {
                            TokenGroupAccountHeaderRow(
                                data = header,
                                modifier = Modifier.tokenGroupRowDecoration(
                                    currentIndex = 0,
                                    lastIndex = lastIndex,
                                ),
                            )
                        },
                    )
                }

                val indexOffset = if (section.accountHeader != null) 1 else 0
                section.items.forEachIndexed { itemIndex, single ->
                    add(
                        TokenSelectorRow(key = "token_${single.id}_$index") {
                            SingleUserAssetItem(
                                item = single,
                                modifier = Modifier.tokenGroupRowDecoration(
                                    currentIndex = indexOffset + itemIndex,
                                    lastIndex = lastIndex,
                                ),
                                shouldUsePriceBlock = false,
                            )
                        },
                    )
                }
            }
        }
    }
}

/**
 * Groups consecutive rows into one rounded card: the first row rounds its top, the last its bottom, and
 * the rows between stay square, so a run of rows reads as a single block.
 *
 * Public so that lists outside the token selector — the crypto search screen's market block, for
 * instance — can carry the same block treatment instead of re-declaring the radius and colour.
 *
 * @param currentIndex position of this row inside its group
 * @param lastIndex index of the group's last row; equal to [currentIndex] for a single-row group, which
 * rounds every corner
 */
@Composable
fun Modifier.tokenGroupRowDecoration(currentIndex: Int, lastIndex: Int): Modifier {
    val radius = 24.dp
    val shape = remember(currentIndex, lastIndex, radius) {
        when {
            currentIndex == 0 && lastIndex == 0 -> RoundedCornerShape(radius)
            currentIndex == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
            currentIndex == lastIndex -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
            else -> null
        }
    }
    val color = TangemTheme.colors3.bg.secondary
    val surfaceOpacity = LocalShtorkaSurfaceOpacity.current

    return (if (shape != null) this.clip(shape) else this)
        .drawBehind { drawRect(color = color.copy(alpha = color.alpha * surfaceOpacity())) }
}

@Composable
private fun WalletHeaderSection(section: TokenSelectorSectionUM.WalletHeader, horizontalPadding: Dp) {
    Row(
        modifier = Modifier
            .padding(top = 16.dp, bottom = 8.dp)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = section.walletName,
            style = TangemTheme.typography2.subheadlineMedium14,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TangemDeviceIcon(
            state = section.deviceIcon,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TokenGroupAccountHeaderRow(data: AccountHeaderData, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            imageVector = ImageVector.vectorResource(data.cryptoPortfolioIcon.value.getResId()),
            tint = data.cryptoPortfolioIcon.color.getUiColor(),
            contentDescription = null,
        )
        Text(
            text = data.accountName.resolveReference(),
            style = TangemTheme.typography2.captionMedium12,
            color = TangemTheme.colors3.text.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}