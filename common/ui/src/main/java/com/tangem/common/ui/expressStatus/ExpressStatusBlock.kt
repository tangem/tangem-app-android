package com.tangem.common.ui.expressStatus

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.expressStatus.state.ExpressLinkUM
import com.tangem.common.ui.expressStatus.state.ExpressStatusItemState
import com.tangem.common.ui.expressStatus.state.ExpressStatusItemUM
import com.tangem.common.ui.expressStatus.state.ExpressStatusUM
import com.tangem.core.ui.R
import com.tangem.core.ui.components.SpacerWMax
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import kotlinx.collections.immutable.persistentListOf
import com.tangem.core.res.R as CoreResR

/**
 * Block with express statuses
 *
 * @param state ui holder
 * @param modifier modifier
 * @see [Figma](https://www.figma.com/design/Vs6SkVsFnUPsSCNwlnVf5U/Android-%E2%80%93-UI?node-id=18459-26521&t=4jox7bfqUiXnm2h1-4)
 */
@Composable
fun ExpressStatusBlock(state: ExpressStatusUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(TangemTheme.shapes.roundedCornersXMedium)
            .background(TangemTheme.colors3.bg.secondary)
            .padding(
                vertical = 14.dp,
                horizontal = 12.dp,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = state.title.resolveReference(),
                style = TangemTheme.typography.subtitle2,
                color = TangemTheme.colors3.text.secondary,
            )
            SpacerWMax()
            AnimatedVisibility(visible = state.link is ExpressLinkUM.Content) {
                val link = remember(this) { state.link as ExpressLinkUM.Content }
                Row(
                    modifier = Modifier.clickable { link.onClick() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(id = link.icon),
                        contentDescription = null,
                        tint = TangemTheme.colors3.icon.secondary,
                        modifier = Modifier
                            .size(16.dp)
                            .padding(end = 2.dp),
                    )
                    Text(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        text = link.text.resolveReference(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TangemTheme.typography.subtitle2,
                        color = TangemTheme.colors3.text.secondary,
                    )
                }
            }
        }

        Column {
            state.statuses.forEachIndexed { index, item ->
                ExpressStatusStep(item, index == state.statuses.lastIndex)
            }
        }
    }
}

@Composable
private fun ExpressStatusStep(status: ExpressStatusItemUM, isLast: Boolean) {
    AnimatedContent(
        targetState = status,
        label = "Exchange Step Change Success",
        transitionSpec = {
            fadeIn(tween(durationMillis = 220)) togetherWith
                fadeOut(tween(durationMillis = 220))
        },
    ) { content ->
        Row {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (content.state) {
                    ExpressStatusItemState.Active -> StepInProgress()
                    ExpressStatusItemState.Default -> StepDefault()
                    ExpressStatusItemState.Done -> Step(
                        iconRes = R.drawable.ic_check_24,
                        iconColor = TangemTheme.colors3.icon.primary,
                        borderColor = TangemTheme.colors3.bg.transparent.secondary,
                    )
                    ExpressStatusItemState.Error -> Step(
                        iconRes = R.drawable.ic_close_24,
                        iconColor = TangemTheme.colors3.icon.accent.red,
                    )
                    ExpressStatusItemState.Warning -> Step(
                        iconRes = R.drawable.ic_close_24,
                        iconColor = TangemTheme.colors3.icon.accent.yellow,
                    )
                }
                if (!isLast) {
                    StepSeparator()
                }
            }
            val textColor = when (status.state) {
                ExpressStatusItemState.Active -> TangemTheme.colors3.text.primary
                ExpressStatusItemState.Default -> TangemTheme.colors3.text.tertiary
                ExpressStatusItemState.Done -> TangemTheme.colors3.text.primary
                ExpressStatusItemState.Error -> TangemTheme.colors3.text.accent.red
                ExpressStatusItemState.Warning -> TangemTheme.colors3.text.accent.yellow
            }
            Text(
                text = content.text.resolveReference(),
                style = TangemTheme.typography.body2,
                color = textColor,
                modifier = Modifier
                    .padding(start = 12.dp),
            )
        }
    }
}

@Composable
private fun StepDefault() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .border(
                width = 1.5.dp,
                color = TangemTheme.colors3.bg.transparent.secondary,
                shape = CircleShape,
            )
            .padding(2.dp),
    )
}

@Composable
private fun Step(iconColor: Color, @DrawableRes iconRes: Int, borderColor: Color = iconColor) {
    Icon(
        painter = painterResource(id = iconRes),
        contentDescription = null,
        tint = iconColor,
        modifier = Modifier
            .size(20.dp)
            .border(
                width = 1.5.dp,
                color = borderColor,
                shape = CircleShape,
            )
            .padding(2.dp),
    )
}

@Composable
private fun StepInProgress() {
    CircularProgressIndicator(
        color = TangemTheme.colors3.icon.primary,
        strokeWidth = 2.dp,
        modifier = Modifier
            .padding(2.dp)
            .size(14.dp),
    )
}

@Composable
private fun StepSeparator() {
    Box(
        modifier = Modifier
            .padding(vertical = 2.dp)
            .size(
                width = 1.5.dp,
                height = 10.dp,
            )
            .background(
                color = TangemTheme.colors3.bg.transparent.secondary,
                shape = CircleShape,
            ),
    )
}

@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun Preview_ExchangeStatusBlock() {
    val state = ExpressStatusUM(
        title = resourceReference(CoreResR.string.express_exchange_status_title),
        link = ExpressLinkUM.Content(
            icon = R.drawable.ic_alert_24,
            text = resourceReference(CoreResR.string.common_go_to_provider),
            onClick = {},
        ),
        statuses = persistentListOf(
            ExpressStatusItemUM(text = stringReference("Done"), state = ExpressStatusItemState.Done),
            ExpressStatusItemUM(text = stringReference("Active"), state = ExpressStatusItemState.Active),
            ExpressStatusItemUM(text = stringReference("Warning"), state = ExpressStatusItemState.Warning),
            ExpressStatusItemUM(text = stringReference("Error"), state = ExpressStatusItemState.Error),
            ExpressStatusItemUM(text = stringReference("Default"), state = ExpressStatusItemState.Default),
        ),
    )

    TangemThemePreview {
        ExpressStatusBlock(state = state)
    }
}