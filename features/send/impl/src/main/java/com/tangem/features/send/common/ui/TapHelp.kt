package com.tangem.features.send.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.features.send.impl.R
import kotlinx.coroutines.delay
import com.tangem.core.res.R as CoreResR

private const val TAP_HELP_KEY = "TAP_HELP_KEY"
private const val TAP_HELP_ANIMATION_DELAY = 500L

internal fun LazyListScope.tapHelp(isDisplay: Boolean, modifier: Modifier = Modifier) {
    item(key = TAP_HELP_KEY) {
        var isWrappedDisplay by remember { mutableStateOf(false) }

        LaunchedEffect(key1 = isDisplay) {
            delay(TAP_HELP_ANIMATION_DELAY)
            isWrappedDisplay = isDisplay
        }

        if (isWrappedDisplay) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = modifier
                    .fillMaxWidth()
                    .animateItem()
                    .padding(top = 20.dp),
            ) {
                val background = TangemTheme.colors3.bg.transparent.secondary
                Icon(
                    painter = painterResource(id = R.drawable.ic_send_hint_shape_12),
                    tint = TangemTheme.colors3.bg.transparent.secondary,
                    contentDescription = null,
                    modifier = Modifier,
                )
                Text(
                    text = stringResourceSafe(id = CoreResR.string.send_summary_tap_hint),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.secondary,
                    modifier = Modifier
                        .clip(TangemTheme.shapes.roundedCornersXMedium)
                        .background(background)
                        .padding(
                            horizontal = 14.dp,
                            vertical = 12.dp,
                        ),
                )
            }
        }
    }
}