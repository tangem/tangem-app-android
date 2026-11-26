@file:Suppress("MagicNumber")

package com.tangem.features.polymarket.impl.crypto.ui.preview

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.tangem.core.ui.ds2.tabnavigation.TangemTabItemUM
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.ui.cryptochart.PolymarketCryptoChart
import com.tangem.features.polymarket.impl.crypto.ui.PolymarketCryptoEventScreen
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoBodyUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoChartSetup
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoEventUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoFooterUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoOutcomeUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoPriceUM
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoResultUM
import com.tangem.utils.StringsSigns.DASH_SIGN
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import java.util.Locale
import kotlin.math.sin

private const val NOW_MILLIS = 1_800_000_000_000L
private const val PRICE_TO_BEAT = 78_541.0

@Preview(name = "Light", showBackground = true, widthDp = 360, heightDp = 900)
@Preview(
    name = "Dark",
    showBackground = true,
    widthDp = 360,
    heightDp = 900,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "Narrow, large font", showBackground = true, widthDp = 320, heightDp = 900, fontScale = 1.5f)
@Composable
private fun PolymarketCryptoEventScreenPreview(
    @PreviewParameter(PolymarketCryptoEventStates::class) state: PolymarketCryptoEventUM,
) {
    TangemThemePreviewRedesign {
        PolymarketCryptoEventScreen(
            state = state,
            chartSetup = PolymarketCryptoChartSetup(
                timeProvider = { NOW_MILLIS },
                formatPrice = { price, digits -> "$" + String.format(Locale.US, "%,.${digits}f", price) },
                formatTime = { "12:00:00" },
            ),
            onBackClick = {},
            onRetryClick = {},
            onGoToLiveClick = {},
            onOutcomeClick = {},
            onQuickBetClick = { _, _ -> },
            onQuickBetDismiss = {},
            onReadMoreClick = {},
            onResolutionSourceClick = {},
        )
    }
}

private class PolymarketCryptoEventStates : PreviewParameterProvider<PolymarketCryptoEventUM> {
    override val values = sequenceOf(
        live(),
        upcoming(),
        endedWithChart(),
        endedWithResult(),
        PolymarketCryptoEventUM.Loading,
    )
}

private fun live() = PolymarketCryptoEventUM.Content(
    title = stringReference("Bitcoin Up or Down - November 19, 12:00PM-12:05PM ET"),
    iconUrl = null,
    categoryLabel = stringReference("Crypto"),
    isLive = true,
    isEnded = false,
    countdown = stringReference("Left: 2:41"),
    priceToBeat = PolymarketCryptoPriceUM.Value(stringReference("$78,541.00")),
    currentPrice = PolymarketCryptoPriceUM.Value(stringReference("$78,553.40")),
    priceMove = TangemPriceChange.State(stringReference("$12.40"), TangemPriceChange.Direction.Up),
    isPriceMoveBelowTitle = false,
    body = chart(freezeAtMillis = null),
    tabs = tabs(selectedIndex = 0),
    footer = PolymarketCryptoFooterUM(
        result = null,
        liveLink = PolymarketCryptoFooterUM.LiveLink.Hidden,
        outcomes = outcomes(isUpEnabled = true),
    ),
    description = stringReference("Resolves to \"Up\" if the price at the end is at or above the price to beat."),
    isDescriptionExpanded = false,
    resolutionDate = stringReference("Nov 19, 2026, 12:05 PM ET"),
    marketOpenedDate = stringReference("Nov 18, 2026, 12:00 PM ET"),
    resolutionSource = null,
)

private fun upcoming() = live().copy(
    isLive = false,
    countdown = stringReference("Starts in 4:12"),
    priceToBeat = PolymarketCryptoPriceUM.Note(stringReference("Starts at 12:05 PM")),
    priceMove = null,
    tabs = tabs(selectedIndex = 1),
    footer = PolymarketCryptoFooterUM(
        result = null,
        liveLink = PolymarketCryptoFooterUM.LiveLink.Shown,
        outcomes = outcomes(isUpEnabled = false),
    ),
)

private fun endedWithChart() = live().copy(
    isLive = false,
    isEnded = true,
    countdown = null,
    currentPrice = PolymarketCryptoPriceUM.Value(stringReference(DASH_SIGN)),
    priceMove = null,
    body = chart(freezeAtMillis = NOW_MILLIS),
    footer = PolymarketCryptoFooterUM(
        result = stringReference("Hold on, determining winner..."),
        liveLink = PolymarketCryptoFooterUM.LiveLink.Loading,
        outcomes = persistentListOf(),
    ),
)

private fun endedWithResult() = live().copy(
    isLive = false,
    isEnded = true,
    countdown = null,
    currentPrice = PolymarketCryptoPriceUM.Value(stringReference("$78,512.90")),
    priceMove = TangemPriceChange.State(stringReference("$28.10"), TangemPriceChange.Direction.Down),
    body = PolymarketCryptoBodyUM.Result(
        PolymarketCryptoResultUM(title = stringReference("Down won"), accent = PolymarketOutcomeAccent.Error),
    ),
    footer = PolymarketCryptoFooterUM(
        result = null,
        liveLink = PolymarketCryptoFooterUM.LiveLink.Shown,
        outcomes = persistentListOf(),
    ),
)

private fun chart(freezeAtMillis: Long?) = PolymarketCryptoBodyUM.Chart(
    chartId = "preview",
    points = List(size = 120) { index ->
        PolymarketCryptoChart.Point(
            timestampMillis = NOW_MILLIS - (120 - index) * 1_000L,
            price = PRICE_TO_BEAT + 24 * sin(index * 0.11),
        )
    }.toImmutableList(),
    targetPrice = PRICE_TO_BEAT,
    targetLabel = stringReference("Target $78,541.00"),
    freezeAtMillis = freezeAtMillis,
    minimumPriceSpan = PRICE_TO_BEAT * 0.0003,
)

private fun tabs(selectedIndex: Int): ImmutableList<TangemTabItemUM> {
    return listOf("12:05 PM", "12:10 PM", "12:15 PM", "12:20 PM", "12:25 PM").mapIndexed { index, label ->
        TangemTabItemUM.Content(
            id = label,
            label = stringReference(label),
            counter = stringReference("Live").takeIf { index == 0 },
            isSelected = index == selectedIndex,
            onClick = {},
        )
    }.toImmutableList()
}

private fun outcomes(isUpEnabled: Boolean) = persistentListOf(
    PolymarketCryptoOutcomeUM(
        assetId = "up",
        title = stringReference("Up"),
        price = stringReference(if (isUpEnabled) "53¢" else DASH_SIGN),
        accent = PolymarketOutcomeAccent.Info,
        isEnabled = isUpEnabled,
    ),
    PolymarketCryptoOutcomeUM(
        assetId = "down",
        title = stringReference("Down"),
        price = stringReference("48¢"),
        accent = PolymarketOutcomeAccent.Error,
        isEnabled = true,
    ),
)