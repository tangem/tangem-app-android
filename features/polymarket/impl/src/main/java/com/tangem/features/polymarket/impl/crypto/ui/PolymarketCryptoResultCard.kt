package com.tangem.features.polymarket.impl.crypto.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.loader.TangemLoader
import com.tangem.core.ui.ds2.loader.TangemLoaderSize
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_down_24
import com.tangem.core.ui.res.generated.icons.ic_arrow_up_24
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.crypto.ui.state.PolymarketCryptoResultUM

/** The height of the price chart: its plot, the gap under it and the line of the time axis. */
internal val CryptoChartHeight = 388.dp

private val ResultCardShape = RoundedCornerShape(24.dp)

/** The result of an ended window, as tall as the chart whose place it takes. */
@Composable
internal fun PolymarketCryptoResultCard(
    result: PolymarketCryptoResultUM,
    eventTitle: TextReference,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = CryptoChartHeight)
            .clip(ResultCardShape)
            .background(TangemTheme.colors3.bg.secondary)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        ResultIcon(accent = result.accent)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = result.title.resolveReference(),
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography3.heading.small,
                textAlign = TextAlign.Center,
            )
            Text(
                text = eventTitle.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.caption.medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ResultIcon(accent: PolymarketOutcomeAccent?) {
    val background = when (accent) {
        PolymarketOutcomeAccent.Info -> TangemTheme.colors3.bg.status.infoSubtle
        PolymarketOutcomeAccent.Error -> TangemTheme.colors3.bg.status.errorSubtle
        PolymarketOutcomeAccent.Neutral -> TangemTheme.colors3.bg.tertiary
        null -> TangemTheme.colors3.bg.transparent.primary
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (accent == null) {
            TangemLoader(color = TangemTheme.colors3.icon.secondary, size = TangemLoaderSize.X24)
        } else {
            Icon(
                imageVector = if (accent == PolymarketOutcomeAccent.Error) {
                    Icons.ic_arrow_down_24
                } else {
                    Icons.ic_arrow_up_24
                },
                tint = when (accent) {
                    PolymarketOutcomeAccent.Info -> TangemTheme.colors3.icon.accent.blue
                    PolymarketOutcomeAccent.Error -> TangemTheme.colors3.icon.accent.red
                    PolymarketOutcomeAccent.Neutral -> TangemTheme.colors3.icon.primary
                },
                contentDescription = null,
            )
        }
    }
}