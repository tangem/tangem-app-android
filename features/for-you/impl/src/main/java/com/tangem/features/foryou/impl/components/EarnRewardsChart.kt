package com.tangem.features.foryou.impl.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.haze.hazeSourceTangem
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.features.foryou.impl.components.state.DonutChartUM
import com.tangem.features.foryou.impl.components.state.DonutSegmentColor
import com.tangem.features.foryou.impl.components.state.DonutSegmentUM
import com.tangem.features.foryou.impl.entity.EarnRewardsChartUM
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal

@Composable
internal fun EarnRewardsChart(state: EarnRewardsChartUM, modifier: Modifier = Modifier) {
    var cardBoundsInWindow by remember { mutableStateOf(Rect.Zero) }

    TangemSurface(
        modifier = modifier
            .hazeSourceTangem()
            .onGloballyPositioned { cardBoundsInWindow = it.boundsInWindow() },
        color = TangemTheme.colors3.bg.secondary,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DonutChartBlock(donutChartUM = state.donutChart, cardBoundsInWindow = cardBoundsInWindow)

            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    // TODO: Lokalise key for the label above the yearly total ("Max potential rewards")
                    text = "Max potential rewards",
                    color = TangemTheme.colors3.text.secondary,
                    style = TangemTheme.typography3.heading.small,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = state.maxPotentialReward.resolveReference(),
                        color = TangemTheme.colors3.text.primary,
                        style = TangemTheme.typography3.heading.small,
                    )
                    InfoButton(onClick = state.onInfoClick)
                }
            }
        }
    }
}

@Composable
private fun InfoButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false),
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.ic_info_20,
            // TODO: Lokalise key for the content description of the info button ("Max potential rewards")
            contentDescription = "Max potential rewards",
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.size(20.dp),
        )
    }
}

// region Preview
@Suppress("MagicNumber")
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnRewardsChart_Preview() {
    TangemThemePreviewRedesign {
        Box(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(16.dp),
        ) {
            EarnRewardsChart(
                state = EarnRewardsChartUM(
                    donutChart = DonutChartUM.Loaded(
                        totalAmount = stringReference("$455.83/year"),
                        donutSegmentList = persistentListOf(
                            DonutSegmentUM(
                                color = DonutSegmentColor.Blue,
                                weight = BigDecimal("0.86"),
                                title = stringReference("Main Account"),
                                fiatValue = stringReference("$394/year"),
                            ),
                            DonutSegmentUM(
                                color = DonutSegmentColor.Violet,
                                weight = BigDecimal("0.10"),
                                title = stringReference("Family Account"),
                                fiatValue = stringReference("$41.83/year"),
                            ),
                            DonutSegmentUM(
                                color = DonutSegmentColor.Red,
                                weight = BigDecimal("0.04"),
                                title = stringReference("Another Account"),
                                fiatValue = stringReference("$20/year"),
                            ),
                        ),
                        onSegmentTap = {},
                        caption = stringReference("Possible rewards"),
                    ),
                    maxPotentialReward = stringReference("$455.83/year"),
                    onInfoClick = {},
                ),
            )
        }
    }
}
// endregion