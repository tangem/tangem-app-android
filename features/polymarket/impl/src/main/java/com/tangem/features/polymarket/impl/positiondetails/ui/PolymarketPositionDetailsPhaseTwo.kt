package com.tangem.features.polymarket.impl.positiondetails.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_16
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardIcon
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.common.ui.PolymarketResolutionSourceRow
import com.tangem.features.polymarket.impl.common.ui.polymarketPnlColor
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Content
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.CurrentValue
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Payout
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.PhaseTwo
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Pnl

private const val PAYOUT_GLOW_ALPHA = 0.14f
private const val PAYOUT_GLOW_RADIUS_FACTOR = 1.25f

@Composable
internal fun PolymarketPositionDetailsPhaseTwoContent(
    state: Content.Data,
    phaseTwo: PhaseTwo,
    isBalanceHidden: Boolean,
    contentPadding: PaddingValues,
    footerHeight: Int,
) {
    var explanation by rememberSaveable { mutableStateOf<Pnl?>(null) }
    val bottomPadding = with(LocalDensity.current) { footerHeight.toDp() } + 16.dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(bottom = bottomPadding),
    ) {
        PhaseTwoSummary(
            summary = state.summary,
            badgeStatus = phaseTwo.outcomeBadgeStatus,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.notice?.let { notice ->
                PolymarketPositionNotice(
                    notice = notice,
                    isPhaseTwo = true,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.event?.let { PositionEventCard(state = it) }
                PositionValueTiles(
                    currentValue = phaseTwo.currentValue,
                    payout = phaseTwo.payout,
                    isBalanceHidden = isBalanceHidden,
                    onUnrealizedPnlClick = { explanation = Pnl.Unrealized },
                )
                PolymarketPositionPriceRange(state = phaseTwo.priceRange)
                phaseTwo.realizedPnl?.let { realizedPnl ->
                    RealizedPnlTile(
                        state = realizedPnl,
                        isBalanceHidden = isBalanceHidden,
                        onClick = { explanation = Pnl.Realized },
                    )
                }
            }
            PhaseTwoInformation(
                information = state.information,
                quantity = state.metrics.quantity,
                isBalanceHidden = isBalanceHidden,
            )
        }
    }
    PolymarketPositionPnlSheet(pnl = explanation, onDismiss = { explanation = null })
}

@Composable
private fun PhaseTwoSummary(
    summary: PolymarketPositionDetailsUM.Summary,
    badgeStatus: TangemBadge.Status,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PolymarketCardIcon(
            iconUrl = summary.iconUrl,
            modifier = Modifier
                .padding(bottom = 16.dp)
                .size(72.dp),
        )
        Text(
            text = summary.title.resolveReference(),
            style = TangemTheme.typography3.heading.small,
            color = TangemTheme.colors3.text.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResourceSafe(R.string.prediction_place_you_vote),
                style = TangemTheme.typography3.caption.medium,
                color = TangemTheme.colors3.text.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TangemBadge(
                modifier = Modifier.weight(1f, fill = false),
                text = summary.outcomeLabel,
                status = badgeStatus,
                size = TangemBadge.Size.X6,
            )
        }
    }
}

@Composable
private fun PositionValueTiles(
    currentValue: CurrentValue,
    payout: Payout?,
    isBalanceHidden: Boolean,
    onUnrealizedPnlClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CurrentValueTile(
            state = currentValue,
            isBalanceHidden = isBalanceHidden,
            onClick = onUnrealizedPnlClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
        payout?.let { estimate ->
            PayoutTile(
                state = estimate,
                isBalanceHidden = isBalanceHidden,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun CurrentValueTile(
    state: CurrentValue,
    isBalanceHidden: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clickLabel = stringResourceSafe(R.string.prediction_positions_unrealized_pnl)
    TangemSurface(
        modifier = modifier.semantics { onClick(label = clickLabel, action = null) },
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TileCaption(
                title = resourceReference(R.string.prediction_positions_current_value),
                hasHint = true,
            )
            Text(
                text = state.value.orMaskWithStars(isBalanceHidden).resolveReference(),
                style = TangemTheme.typography3.heading.small,
                color = TangemTheme.colors3.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            TangemPriceChange(state = state.pnl.copy(value = state.pnl.value.orMaskWithStars(isBalanceHidden)))
        }
    }
}

@Composable
private fun PayoutTile(state: Payout, isBalanceHidden: Boolean, modifier: Modifier = Modifier) {
    val glowColor = TangemTheme.colors3.bg.status.warning.copy(alpha = PAYOUT_GLOW_ALPHA)
    TangemSurface(
        modifier = modifier,
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val radius = maxOf(size.width, size.height) * PAYOUT_GLOW_RADIUS_FACTOR
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glowColor, Color.Transparent),
                            center = Offset(x = 0f, y = size.height),
                            radius = radius,
                        ),
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TileCaption(
                    title = resourceReference(R.string.prediction_positions_if_you_win),
                    hasHint = false,
                )
                Text(
                    text = state.value.orMaskWithStars(isBalanceHidden).resolveReference(),
                    style = TangemTheme.typography3.heading.small,
                    color = TangemTheme.colors3.text.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.profitAmount?.let { profitAmount ->
                    TangemBadge(
                        modifier = Modifier.padding(top = 2.dp),
                        text = resourceReference(
                            R.string.prediction_positions_profit_amount,
                            wrappedList(profitAmount.orMaskWithStars(isBalanceHidden)),
                        ),
                        status = TangemBadge.Status.Warning,
                        size = TangemBadge.Size.X4,
                    )
                }
            }
        }
    }
}

@Composable
private fun RealizedPnlTile(
    state: TangemPriceChange.State,
    isBalanceHidden: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clickLabel = stringResourceSafe(R.string.prediction_positions_realized_pnl)
    TangemSurface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { onClick(label = clickLabel, action = null) },
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TileCaption(
                title = resourceReference(R.string.prediction_positions_realized_pnl),
                hasHint = true,
            )
            Text(
                text = state.value.orMaskWithStars(isBalanceHidden).resolveReference(),
                style = TangemTheme.typography3.heading.small,
                color = state.direction.polymarketPnlColor(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TileCaption(title: TextReference, hasHint: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f, fill = false),
            text = title.resolveReference(),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (hasHint) {
            Icon(
                imageVector = Icons.ic_info_16,
                contentDescription = null,
                tint = TangemTheme.colors3.icon.secondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun PhaseTwoInformation(
    information: PolymarketPositionDetailsUM.Information,
    quantity: TextReference,
    isBalanceHidden: Boolean,
) {
    Column {
        PhaseTwoInfoRow(
            title = resourceReference(R.string.prediction_positions_notional),
            value = information.invested.orMaskWithStars(isBalanceHidden),
            divider = true,
        )
        PhaseTwoInfoRow(
            title = resourceReference(R.string.prediction_positions_quantity),
            value = quantity.orMaskWithStars(isBalanceHidden),
            divider = true,
        )
        PhaseTwoInfoRow(
            title = resourceReference(R.string.prediction_positions_status),
            value = information.status,
            divider = information.endDate != null || information.resolutionSource != null,
        )
        information.endDate?.let { endDate ->
            PhaseTwoInfoRow(
                title = resourceReference(R.string.prediction_details_resolution_date),
                value = endDate,
                divider = information.resolutionSource != null,
            )
        }
        information.resolutionSource?.let { source ->
            PolymarketResolutionSourceRow(state = source, onOpenUrl = information.onResolutionSourceClick)
        }
    }
}

@Composable
private fun PhaseTwoInfoRow(title: TextReference, value: TextReference, divider: Boolean) {
    TangemRow(
        divider = divider,
        titleSlot = { TangemRowText(text = title, role = TangemRowTextRole.Title, maxLines = Int.MAX_VALUE) },
        valueSlot = { TangemRowText(text = value, role = TangemRowTextRole.Value, maxLines = Int.MAX_VALUE) },
    )
}