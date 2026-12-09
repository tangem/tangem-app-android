package com.tangem.features.polymarket.impl.main.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_right_16
import com.tangem.features.polymarket.impl.common.ui.PolymarketReloadPrompt
import com.tangem.features.polymarket.impl.main.ui.state.PolymarketPositionsPreviewUM
import com.tangem.features.polymarket.impl.positions.ui.PolymarketPositionCard
import com.tangem.features.polymarket.impl.positions.ui.PolymarketPositionCardSkeleton
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PolymarketPositionsPreview(
    state: PolymarketPositionsPreviewUM,
    modifier: Modifier = Modifier,
    onActiveClick: (() -> Unit)? = null,
    onFinishedClick: (() -> Unit)? = null,
) {
    if (!state.isVisible && onFinishedClick == null) return

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResourceSafe(R.string.prediction_positions_main_title),
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography3.heading.small,
            )
            onFinishedClick?.takeIf { state.hasFinished }?.let { onClick ->
                TangemButton(
                    text = resourceReference(R.string.prediction_positions_finished),
                    iconEnd = TangemIconUM.Icon(imageVector = Icons.ic_chevron_right_16),
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X9,
                    onClick = onClick,
                )
            }
        }
        PositionsPreviewBody(state = state)
        if (state is PolymarketPositionsPreviewUM.Content && state.hasMoreActive) {
            onActiveClick?.let { onClick ->
                TangemButton(
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    text = resourceReference(R.string.prediction_positions_view_all_active),
                    variant = TangemButton.Variant.Secondary,
                    size = TangemButton.Size.X9,
                    onClick = onClick,
                )
            }
        }
    }
}

@Composable
private fun PositionsPreviewBody(state: PolymarketPositionsPreviewUM) {
    when (state) {
        PolymarketPositionsPreviewUM.Loading -> PolymarketPositionCardSkeleton()
        is PolymarketPositionsPreviewUM.Error -> PolymarketReloadPrompt(
            text = resourceReference(R.string.prediction_positions_load_error),
            onReloadClick = state.onRetry,
        )
        is PolymarketPositionsPreviewUM.Row -> Unit
        is PolymarketPositionsPreviewUM.Content -> {
            state.positions.forEach { PolymarketPositionCard(state = it, isBalanceHidden = state.isBalanceHidden) }
            if (state.positions.isEmpty() && state.onRetry == null) {
                PolymarketPositionsEmptyState()
            }
            state.onRetry?.let { onRetry ->
                Text(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClick = onRetry)
                        .heightIn(min = 48.dp)
                        .padding(vertical = 12.dp),
                    text = stringResourceSafe(R.string.prediction_main_data_outdated),
                    color = TangemTheme.colors3.text.secondary,
                    style = TangemTheme.typography3.caption.medium,
                )
            }
        }
    }
}

@Preview(name = "Empty Light", showBackground = true, widthDp = 360)
@Preview(name = "Empty Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Empty Narrow", showBackground = true, widthDp = 320)
@Preview(name = "Empty Large Font", showBackground = true, widthDp = 320, fontScale = 2f)
@Composable
private fun PolymarketPositionsEmptyPreview() {
    TangemThemePreviewRedesign {
        PolymarketPositionsPreview(
            state = PolymarketPositionsPreviewUM.Content(persistentListOf(), hasFinished = true),
            modifier = Modifier.background(TangemTheme.colors3.bg.primary).padding(vertical = 16.dp),
            onActiveClick = {},
            onFinishedClick = {},
        )
    }
}