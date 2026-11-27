package com.tangem.features.commonfeatures.impl.portfolioselector.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.userwallet.CardImage
import com.tangem.common.ui.userwallet.getBalanceValueAndFlickerState
import com.tangem.common.ui.userwallet.getInformationValue
import com.tangem.common.ui.userwallet.state.UserWalletItemUM
import com.tangem.core.ui.components.text.applyBladeBrush
import com.tangem.core.ui.decorations.roundedShapeItemDecoration
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.checkbox.TangemCheckmark
import com.tangem.core.ui.ds2.row.*
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.conditional
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.LocalCanScrollBackward
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.PortfolioSelectorTestTags
import com.tangem.features.commonfeatures.impl.R
import com.tangem.features.commonfeatures.impl.portfolioselector.converter.PortfolioSelectorGroupPositionsConverter
import com.tangem.features.commonfeatures.impl.portfolioselector.entity.PortfolioSelectorItemUM
import com.tangem.features.commonfeatures.impl.portfolioselector.entity.PortfolioSelectorUM
import com.tangem.utils.StringsSigns.DOT
import kotlinx.collections.immutable.toImmutableList

private const val DISABLED_WALLET_ALPHA = 0.5f
private const val MODAL_GROUP_BACKGROUND_ALPHA = 0.6f

@Composable
internal fun PortfolioSelectorContentV3(
    state: PortfolioSelectorUM,
    modifier: Modifier = Modifier,
    lazyListState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(vertical = 16.dp),
) {
    CompositionLocalProvider(
        LocalCanScrollBackward provides
            lazyListState.canScrollBackward,
    ) {
        val items = state.items

        LazyColumn(
            modifier = modifier,
            state = lazyListState,
            contentPadding = contentPadding,
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.id },
            ) { index, item ->
                PortfolioSelectorListItem(
                    item = item,
                    index = index,
                    isMultiChoiceEnabled = state.isMultiChoiceEnabled,
                )
            }
        }
    }
}

/**
 * Non-lazy [PortfolioSelectorContentV3] for containers that can't host a lazy list, like the DS3 modal.
 * The modal is glass, so the groups are translucent and the rows show the balance alone.
 *
 * @param isSelectionShown rows also show the token count, and in single choice only the picked row shows a
 * checkmark
 */
@Composable
internal fun PortfolioSelectorColumnContent(
    state: PortfolioSelectorUM,
    modifier: Modifier = Modifier,
    isSelectionShown: Boolean = false,
) {
    val groupBackgroundColor = TangemTheme.colors3.bg.tertiary.copy(alpha = MODAL_GROUP_BACKGROUND_ALPHA)
    Column(modifier = modifier) {
        state.items.forEachIndexed { index, item ->
            key(item.id) {
                PortfolioSelectorListItem(
                    item = item,
                    index = index,
                    isMultiChoiceEnabled = state.isMultiChoiceEnabled,
                    groupBackgroundColor = groupBackgroundColor,
                    isInformationShown = isSelectionShown,
                    isSelectionShown = isSelectionShown,
                )
            }
        }
    }
}

@Composable
private fun PortfolioSelectorListItem(
    item: PortfolioSelectorItemUM,
    index: Int,
    isMultiChoiceEnabled: Boolean,
    groupBackgroundColor: Color = TangemTheme.colors3.bg.tertiary,
    isInformationShown: Boolean = true,
    isSelectionShown: Boolean = false,
) {
    val pos = item.groupPosition
    val decoration = Modifier
        .conditional(pos.isGroupStart && index != 0) {
            padding(top = 8.dp)
        }
        .roundedShapeItemDecoration(
            currentIndex = pos.indexInGroup,
            lastIndex = pos.lastIndexInGroup,
            backgroundColor = groupBackgroundColor,
            radius = 24.dp,
            addDefaultPadding = false,
        )

    when (item) {
        is PortfolioSelectorItemUM.Portfolio -> PortfolioSelectorItem(
            walletModel = item.item,
            isSelected = item.isSelected,
            endBadge = item.endBadge,
            isCheckmarkShown = isMultiChoiceEnabled || isSelectionShown && item.isSelected,
            isInformationShown = isInformationShown,
            modifier = decoration
                .clickable(enabled = item.item.isEnabled, onClick = item.item.onClick)
                .conditional(!item.item.isEnabled) { alpha(DISABLED_WALLET_ALPHA) }
                .testTag(PortfolioSelectorTestTags.WALLET_ITEM),
        )
        is PortfolioSelectorItemUM.GroupTitle -> WalletNameRow(
            model = item,
            isMultiChoiceEnabled = isMultiChoiceEnabled,
            modifier = decoration,
        )
    }
}

@Composable
private fun PortfolioSelectorItem(
    walletModel: UserWalletItemUM,
    isSelected: Boolean,
    endBadge: TextReference?,
    isCheckmarkShown: Boolean,
    isInformationShown: Boolean,
    modifier: Modifier = Modifier,
) {
    TangemRow(
        modifier = modifier,
        contentLead = TangemRowContentLead.Start,
        verticalAlignment = TangemRowVerticalAlignment.Center,
        startSlot = {
            CardImage(
                modifier = Modifier.size(width = 40.dp, height = 26.dp),
                imageState = walletModel.imageState,
            )
        },
        titleSlot = { TangemRowText(text = walletModel.name.resolveReference(), role = TangemRowTextRole.Title) },
        subtitleSlot = {
            if (isInformationShown) {
                InfoRow(walletModel.information, walletModel.balance)
            } else {
                BalanceText(walletModel.balance)
            }
        },
        endSlot = {
            if (endBadge != null) {
                TangemBadge(text = endBadge, size = TangemBadge.Size.X6)
            }
            if (isCheckmarkShown) {
                TangemCheckmark(
                    checked = isSelected,
                    isEnabled = walletModel.isEnabled,
                    onCheckedChange = {
                        walletModel.onClick()
                    },
                )
            }
        },
    )
}

@Composable
private fun RowScope.InfoRow(informationModel: UserWalletItemUM.Information, balance: UserWalletItemUM.Balance) {
    val information = getInformationValue(informationModel)

    if (information == null) {
        TangemShimmer(style = TangemTheme.typography3.caption.medium)
    } else {
        TangemRowText(text = information, role = TangemRowTextRole.Subtitle)
    }

    if (balance !is UserWalletItemUM.Balance.Locked) {
        TangemRowText(text = " $DOT ", role = TangemRowTextRole.Subtitle)
    }
    BalanceText(balance)
}

@Composable
private fun BalanceText(balance: UserWalletItemUM.Balance) {
    val (balanceValue, isFlickering) = getBalanceValueAndFlickerState(balance)

    when {
        balance is UserWalletItemUM.Balance.Locked -> {
            Icon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_lock_24),
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .size(12.dp),
            )
        }
        balanceValue == null -> TangemShimmer(style = TangemTheme.typography3.caption.medium)
        else -> {
            Text(
                text = balanceValue,
                style = TangemTheme.typography3.caption.medium.applyBladeBrush(
                    isEnabled = isFlickering,
                    textColor = TangemTheme.colors3.text.secondary,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WalletNameRow(
    model: PortfolioSelectorItemUM.GroupTitle,
    isMultiChoiceEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val onClick = model.onClick?.takeIf { isMultiChoiceEnabled }

    TangemRow(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        contentLead = TangemRowContentLead.Start,
        titleSlot = {
            TangemRowText(model.name.resolveReference(), role = TangemRowTextRole.Title)
            TangemDeviceIcon(
                state = model.deviceIcon,
                modifier = Modifier.size(20.dp),
            )
        },
        endSlot = {
            if (onClick != null) {
                TangemCheckmark(
                    checked = model.isSelected,
                    onCheckedChange = { onClick() },
                )
            }
        },
    )
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview(@PreviewParameter(PortfolioSelectorPreviewStateProvider::class) params: PortfolioSelectorUM) {
    val state = remember(params) {
        params.copy(items = PortfolioSelectorGroupPositionsConverter().convert(params.items).toImmutableList())
    }
    TangemThemePreviewRedesign {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            PortfolioSelectorContentV3(
                state = state,
                modifier = Modifier
                    .background(color = TangemTheme.colors3.bg.primary)
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview_PortfolioSelectorColumnContent_Selection(
    @PreviewParameter(PortfolioSelectorPreviewStateProvider::class) params: PortfolioSelectorUM,
) {
    val state = remember(params) {
        params.copy(items = PortfolioSelectorGroupPositionsConverter().convert(params.items).toImmutableList())
    }
    TangemThemePreviewRedesign {
        PortfolioSelectorColumnContent(
            state = state,
            isSelectionShown = true,
            modifier = Modifier
                .background(color = TangemTheme.colors3.bg.primary)
                .padding(horizontal = 16.dp),
        )
    }
}