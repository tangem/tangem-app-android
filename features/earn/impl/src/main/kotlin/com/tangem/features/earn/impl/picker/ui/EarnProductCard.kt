package com.tangem.features.earn.impl.picker.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.checkbox.TangemCheckmark
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.LocalIsInDarkTheme
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemeRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_checkmark_16
import com.tangem.features.earn.impl.picker.ui.state.EarnProductCardUM
import com.tangem.features.earn.impl.ui.EarnBadge
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.first

@Composable
internal fun EarnProductCards(
    products: ImmutableList<EarnProductCardUM>,
    isCardsLayout: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isCardsLayout) {
        EarnProductBadgeCards(products = products, modifier = modifier)
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = PAGE_MARGIN, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
    ) {
        products.forEach { card -> EarnProductCard(card = card) }
    }
}

@Composable
private fun EarnProductBadgeCards(products: ImmutableList<EarnProductCardUM>, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val cardWidth = minOf(BADGE_CARD_WIDTH, maxWidth - PAGE_MARGIN * 2)
        val scrollState = rememberScrollState()
        CenterSelectedCard(
            scrollState = scrollState,
            selectedIndex = products.indexOfFirst { it.isSelected },
            viewportWidth = maxWidth,
            cardWidth = cardWidth,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .selectableGroup()
                .padding(horizontal = PAGE_MARGIN, vertical = 12.dp)
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(CARD_SPACING),
        ) {
            products.forEach { card -> EarnProductBadgeCard(card = card, width = cardWidth) }
        }
    }
}

@Composable
private fun CenterSelectedCard(scrollState: ScrollState, selectedIndex: Int, viewportWidth: Dp, cardWidth: Dp) {
    val density = LocalDensity.current
    var hasScrolled by remember { mutableStateOf(false) }
    LaunchedEffect(selectedIndex, viewportWidth, cardWidth) {
        if (selectedIndex < 0) return@LaunchedEffect
        snapshotFlow { scrollState.viewportSize }.first { it > 0 }
        val target = with(density) {
            val cardLeft = PAGE_MARGIN + (cardWidth + CARD_SPACING) * selectedIndex
            (cardLeft - (viewportWidth - cardWidth) / 2).roundToPx()
        }.coerceIn(0, scrollState.maxValue)
        if (hasScrolled) {
            scrollState.animateScrollTo(target)
        } else {
            hasScrolled = true
            scrollState.scrollTo(target)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EarnProductBadgeCard(card: EarnProductCardUM, width: Dp, modifier: Modifier = Modifier) {
    val colors = TangemTheme.colors3
    val background = if (card.isSelected) colors.bg.inverse else colors.bg.transparent.primary
    val titleColor = if (card.isSelected) colors.text.inverse.secondary else colors.text.secondary
    val rateColor = if (card.isSelected) colors.text.inverse.primary else colors.text.primary

    Box(modifier = modifier.width(width).fillMaxHeight()) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .heightIn(min = BADGE_CARD_MIN_HEIGHT)
                .clip(CARD_SHAPE)
                .background(background)
                .selectable(selected = card.isSelected, role = Role.RadioButton, onClick = card.onClick)
                .padding(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = card.title.resolveReference(),
                    style = TangemTheme.typography3.caption.medium,
                    color = titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (card.isSelected) {
                    SelectedCardAccessories(isSelected = true) {
                        TangemCheckmark(checked = true, onCheckedChange = null)
                    }
                } else {
                    Spacer(modifier = Modifier.size(CHECKMARK_SIZE))
                }
            }
            Spacer(modifier = Modifier.weight(1f).heightIn(min = 8.dp))
            Text(
                text = card.rate.resolveReference(),
                style = TangemTheme.typography3.heading.small,
                color = rateColor,
            )
            if (card.badges.isNotEmpty()) {
                SelectedCardAccessories(isSelected = card.isSelected) {
                    FlowRow(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        // FlowRow sizes its intrinsic height from the items' min intrinsic widths (the longest word),
                        // so the cards' IntrinsicSize.Max height missed a wrapped badge line and clipped it
                        card.badges.forEach { badge ->
                            EarnBadge(badge = badge, modifier = Modifier.width(IntrinsicSize.Max))
                        }
                    }
                }
            }
        }
        if (card.isIncentivised) {
            TangemGlowRing(
                variant = TangemGlowRing.Variant.Info,
                cornerRadius = CARD_CORNER_RADIUS,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

/** The selected card is painted in the inverse colors, so its badges and checkmark take the opposite theme. */
@Composable
private fun SelectedCardAccessories(isSelected: Boolean, content: @Composable () -> Unit) {
    if (!isSelected) {
        content()
        return
    }
    CompositionLocalProvider(LocalIsInDarkTheme provides !LocalIsInDarkTheme.current) {
        TangemThemeRedesign(content = content)
    }
}

@Composable
private fun EarnProductCard(card: EarnProductCardUM, modifier: Modifier = Modifier) {
    val colors = TangemTheme.colors3
    val background = if (card.isSelected) colors.bg.inverse else colors.bg.transparent.primary
    val titleColor = if (card.isSelected) colors.text.inverse.secondary else colors.text.secondary
    val rateColor = if (card.isSelected) colors.text.inverse.primary else colors.text.primary

    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clip(CARD_SHAPE)
            .background(background)
            .selectable(selected = card.isSelected, role = Role.RadioButton, onClick = card.onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = card.title.resolveReference(),
                style = TangemTheme.typography3.caption.medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (card.isSelected) {
                Icon(
                    imageVector = Icons.ic_checkmark_16,
                    contentDescription = null,
                    tint = rateColor,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = card.rate.resolveReference(),
            style = TangemTheme.typography3.heading.small,
            color = rateColor,
        )
    }
}

private val CARD_WIDTH = 173.dp
private val BADGE_CARD_WIDTH = 280.dp
private val BADGE_CARD_MIN_HEIGHT = 116.dp
private val CARD_SPACING = 8.dp
private val CHECKMARK_SIZE = 24.dp
private val CARD_CORNER_RADIUS = 24.dp
private val CARD_SHAPE = RoundedCornerShape(CARD_CORNER_RADIUS)