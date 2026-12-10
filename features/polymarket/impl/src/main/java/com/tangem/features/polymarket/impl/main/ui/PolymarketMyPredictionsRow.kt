package com.tangem.features.polymarket.impl.main.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.avatar.TangemAvatar
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowContentLead
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.shimmers.ProvideTangemShimmer
import com.tangem.core.ui.ds2.shimmers.TangemShimmer
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_predictions_20
import com.tangem.features.polymarket.impl.common.ui.PolymarketCardShape
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Subtitle
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketMyPredictionsRowUM.Value
import com.tangem.utils.StringsSigns.DASH_SIGN

@Composable
internal fun PolymarketMyPredictionsRow(
    state: PolymarketMyPredictionsRowUM,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLoading = state.subtitle == Subtitle.Loading || state.value == Value.Loading
    if (isLoading) {
        ProvideTangemShimmer {
            MyPredictionsRowCard(state = state, onClick = onClick, modifier = modifier)
        }
    } else {
        MyPredictionsRowCard(state = state, onClick = onClick, modifier = modifier)
    }
}

@Composable
private fun MyPredictionsRowCard(
    state: PolymarketMyPredictionsRowUM,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TangemSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        color = TangemTheme.colors3.bg.secondary,
        shape = PolymarketCardShape,
    ) {
        TangemRow(
            contentLead = TangemRowContentLead.Start,
            verticalAlignment = TangemRowVerticalAlignment.Center,
            startSlot = {
                TangemAvatar(
                    state = TangemAvatar.UiState.Icon(
                        imageVector = Icons.ic_predictions_20,
                        appearance = TangemAvatar.Appearance.Info,
                    ),
                    size = TangemAvatar.Size.X40,
                )
            },
            titleSlot = {
                TangemRowText(
                    modifier = Modifier.padding(end = 8.dp),
                    text = stringResourceSafe(R.string.prediction_positions_main_title),
                    role = TangemRowTextRole.Title,
                )
            },
            subtitleSlot = { SubtitleContent(subtitle = state.subtitle) },
            valueSlot = { ValueContent(value = state.value, isBalanceHidden = state.isBalanceHidden) },
            subvalueSlot = {
                TangemRowText(
                    text = stringResourceSafe(R.string.prediction_positions_value),
                    role = TangemRowTextRole.Subvalue,
                )
            },
            onClick = onClick,
        )
    }
}

@Composable
private fun SubtitleContent(subtitle: Subtitle) {
    when (subtitle) {
        Subtitle.Loading -> TextSkeleton(
            style = TangemTheme.typography3.caption.medium,
            width = SubtitleSkeletonWidth,
        )
        Subtitle.Empty -> TangemRowText(
            modifier = Modifier.padding(end = 8.dp),
            text = stringResourceSafe(R.string.prediction_positions_empty_active),
            role = TangemRowTextRole.Subtitle,
        )
        Subtitle.Unavailable -> TangemRowText(
            modifier = Modifier.padding(end = 8.dp),
            text = DASH_SIGN,
            role = TangemRowTextRole.Subtitle,
        )
        is Subtitle.Counts -> {
            val activeText = subtitle.active?.let { stringResourceSafe(R.string.prediction_positions_active_count, it) }
            val resolvedText = subtitle.resolved?.let {
                stringResourceSafe(R.string.prediction_positions_resolved_count, it)
            }
            val text = listOfNotNull(activeText, resolvedText).joinToString(separator = COUNTS_SEPARATOR)
            TangemRowText(
                modifier = Modifier.padding(end = 8.dp),
                text = text,
                role = TangemRowTextRole.Subtitle,
            )
        }
    }
}

@Composable
private fun ValueContent(value: Value, isBalanceHidden: Boolean) {
    when (value) {
        Value.Loading -> TextSkeleton(
            style = TangemTheme.typography3.body.medium,
            width = ValueSkeletonWidth,
        )
        Value.Unavailable -> TangemRowText(
            text = DASH_SIGN,
            role = TangemRowTextRole.Value,
        )
        is Value.Amount -> TangemRowText(
            text = value.text.orMaskWithStars(isBalanceHidden),
            role = TangemRowTextRole.Value,
        )
    }
}

@Composable
private fun TextSkeleton(style: TextStyle, width: Dp) {
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    TangemShimmer(
        modifier = Modifier
            .width(width)
            .height(lineHeight)
            .padding(vertical = 2.dp),
        radius = SkeletonRadius,
    )
}

private const val COUNTS_SEPARATOR = " • "
private val SubtitleSkeletonWidth = 96.dp
private val ValueSkeletonWidth = 64.dp
private val SkeletonRadius = 8.dp

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(
    name = "Dark (ru)",
    showBackground = true,
    widthDp = 360,
    locale = "ru",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PolymarketMyPredictionsRowPreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Counts(active = "2", resolved = "2"),
                    value = Value.Amount("$583.00"),
                ),
                onClick = {},
            )
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Counts(active = "200+", resolved = null),
                    value = Value.Amount("$12,450.00"),
                ),
                onClick = {},
            )
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Empty,
                    value = Value.Amount("$0.00"),
                ),
                onClick = {},
            )
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(),
                onClick = {},
            )
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Unavailable,
                    value = Value.Unavailable,
                ),
                onClick = {},
            )
            PolymarketMyPredictionsRow(
                state = PolymarketMyPredictionsRowUM(
                    subtitle = Subtitle.Counts(active = "2", resolved = "2"),
                    value = Value.Amount("$583.00"),
                    isBalanceHidden = true,
                ),
                onClick = {},
            )
        }
    }
}