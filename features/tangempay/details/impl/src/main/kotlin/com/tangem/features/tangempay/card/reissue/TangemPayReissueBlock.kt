package com.tangem.features.tangempay.card.reissue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resolveAnnotatedReference
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_clock_20

@Composable
internal fun TangemPayReissueBlock(title: TextReference, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ClockCircle(tint = TangemTheme.colors3.icon.secondary)
        Text(
            modifier = Modifier.fillMaxWidth(),
            text = title.resolveAnnotatedReference(),
            color = TangemTheme.colors3.text.secondary,
            style = TangemTheme.typography3.caption.medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun TangemPayDeliveryStatusBlock(
    title: TextReference,
    description: TextReference?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ClockCircle(tint = TangemTheme.colors3.icon.primary)
        Text(
            modifier = Modifier.fillMaxWidth(),
            text = title.resolveReference(),
            color = TangemTheme.colors3.text.primary,
            style = TangemTheme.typography3.body.medium,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = description.resolveReference(),
                color = TangemTheme.colors3.text.secondary,
                style = TangemTheme.typography3.caption.medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ClockCircle(tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(40.dp)
            .background(
                color = TangemTheme.colors3.bg.transparent.primary,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = Icons.ic_clock_20,
            tint = tint,
            contentDescription = null,
        )
    }
}