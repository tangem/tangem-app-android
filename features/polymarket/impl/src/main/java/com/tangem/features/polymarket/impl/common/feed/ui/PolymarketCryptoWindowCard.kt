package com.tangem.features.polymarket.impl.common.feed.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketCryptoWindowUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketEventUM
import com.tangem.features.polymarket.impl.common.feed.ui.state.PolymarketOutcomeUM
import com.tangem.features.polymarket.impl.common.ui.LocalPolymarketPriceAnimationEnabled
import com.tangem.features.polymarket.impl.common.ui.PolymarketEventCardFrame
import com.tangem.features.polymarket.impl.common.ui.PolymarketLiveBadge
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun PolymarketCryptoWindowCard(
    state: PolymarketEventUM,
    window: PolymarketCryptoWindowUM,
    modifier: Modifier = Modifier,
) {
    PolymarketEventCardFrame(
        modifier = modifier,
        title = state.title,
        iconUrl = state.iconUrl,
        onClick = state.onClick,
        titleMetaSpacing = 0.dp,
        // The time range that tells one window from the next closes the title, so the title is never cut.
        titleMaxLines = Int.MAX_VALUE,
        meta = window.priceToBeat?.let { priceToBeat ->
            { TangemRowText(text = priceToBeat, role = TangemRowTextRole.Title) }
        },
    ) {
        Spacer(modifier = Modifier.size(8.dp))
        window.countdown?.let { countdown ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (window.isLive) PolymarketLiveBadge()
                TangemBadge(text = countdown, status = TangemBadge.Status.Warning, size = TangemBadge.Size.X4)
            }
        }
        if (window.outcomes.isNotEmpty()) {
            Spacer(modifier = Modifier.size(16.dp))
            CompositionLocalProvider(LocalPolymarketPriceAnimationEnabled provides true) {
                PolymarketEventOutcomes(outcomes = window.outcomes, isExpanded = true)
            }
        }
    }
}

@Preview(name = "Light", showBackground = true, widthDp = 360)
@Preview(name = "Dark", showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketCryptoWindowCardPreview() {
    TangemThemePreviewRedesign {
        Column(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            listOf(
                previewWindow(isLive = true, countdown = "Left: 4:59"),
                previewWindow(isLive = false, countdown = "Starts in 1:02:03", priceToBeat = null),
                previewWindow(isLive = false, countdown = null, isEnabled = false),
            ).forEach { window ->
                PolymarketCryptoWindowCard(state = previewEvent(), window = window)
            }
        }
    }
}

private fun previewEvent() = PolymarketEventUM(
    id = "window",
    title = stringReference("Bitcoin Up or Down - November 19, 9:20AM-9:25AM ET"),
    iconUrl = null,
    volume = stringReference("$6.3M"),
    rows = persistentListOf(),
    hiddenMarketsCount = 0,
    onClick = {},
)

private fun previewWindow(
    isLive: Boolean,
    countdown: String?,
    priceToBeat: String? = "Price to beat $97,123.45",
    isEnabled: Boolean = true,
) = PolymarketCryptoWindowUM(
    priceToBeat = priceToBeat?.let(::stringReference),
    isLive = isLive,
    countdown = countdown?.let(::stringReference),
    outcomes = persistentListOf(
        PolymarketOutcomeUM(
            assetId = "up",
            title = stringReference("Up"),
            price = stringReference("37¢"),
            isEnabled = isEnabled,
            onClick = {},
        ),
        PolymarketOutcomeUM(
            assetId = "down",
            title = stringReference("Down"),
            price = stringReference("64¢"),
            isEnabled = isEnabled,
            onClick = {},
        ),
    ),
)