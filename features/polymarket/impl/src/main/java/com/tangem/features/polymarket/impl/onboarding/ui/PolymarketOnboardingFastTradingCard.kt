package com.tangem.features.polymarket.impl.onboarding.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.toggle.TangemSwitch
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_16
import com.tangem.core.ui.test.PredictionTestTags
import com.tangem.features.polymarket.impl.onboarding.ui.state.PolymarketOnboardingUM

private val CardShape = RoundedCornerShape(size = 24.dp)

/**
 * The choice to enable fast trading with the tap that starts onboarding.
 *
 * @param isLocked `true` while a run is going: the run has taken the choice, so the switch only shows it.
 */
@Composable
internal fun PolymarketOnboardingFastTradingCard(
    state: PolymarketOnboardingUM.FastTrading,
    isLocked: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = stringResourceSafe(R.string.prediction_session_key_onboarding_toggle)

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CardShape)
                .background(TangemTheme.colors3.bg.secondary)
                .padding(all = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.clickable(
                    onClickLabel = stringResourceSafe(R.string.prediction_session_key_what_is),
                    role = Role.Button,
                    onClick = state.onInfoClick,
                ),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResourceSafe(R.string.prediction_session_key_fast_trading),
                    style = TangemTheme.typography3.caption.medium,
                    color = TangemTheme.colors3.text.secondary,
                )
                Icon(
                    modifier = Modifier.size(16.dp),
                    imageVector = Icons.ic_info_16,
                    tint = TangemTheme.colors3.icon.secondary,
                    contentDescription = null,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = label,
                    style = TangemTheme.typography3.heading.small,
                    color = TangemTheme.colors3.text.primary,
                )
                TangemSwitch(
                    modifier = Modifier.testTag(PredictionTestTags.ONBOARDING_FAST_TRADING_SWITCH),
                    checked = state.isEnabled,
                    onCheckedChange = state.onToggle,
                    isEnabled = !isLocked,
                    contentDescription = label,
                )
            }
        }
        TangemGlowRing(modifier = Modifier.matchParentSize(), cornerRadius = 24.dp)
    }
}

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PolymarketOnboardingFastTradingCardPreview() {
    TangemThemePreviewRedesign {
        var isEnabled by remember { mutableStateOf(true) }

        PolymarketOnboardingFastTradingCard(
            modifier = Modifier
                .background(TangemTheme.colors3.bg.primary)
                .padding(all = 24.dp),
            state = PolymarketOnboardingUM.FastTrading(
                isEnabled = isEnabled,
                onToggle = { isEnabled = it },
                isFaqShown = false,
                onInfoClick = {},
                onFaqDismiss = {},
            ),
            isLocked = false,
        )
    }
}