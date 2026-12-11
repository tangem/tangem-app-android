package com.tangem.feature.tokendetails.presentation.tokendetails.ui.components.staking

import android.content.res.Configuration
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.orMaskWithStars
import com.tangem.core.ui.extensions.resolveReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreview
import com.tangem.core.ui.test.TokenDetailsScreenTestTags
import com.tangem.feature.tokendetails.presentation.tokendetails.TokenDetailsPreviewData.stakingBalanceBlock
import com.tangem.feature.tokendetails.presentation.tokendetails.state.StakingBlockUM
import com.tangem.utils.StringsSigns
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun StakingBalanceBlock(
    state: StakingBlockUM.Staked,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .testTag(TokenDetailsScreenTestTags.STAKING_BLOCK),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.weight(1f),
        ) {
            StakingBalanceTitleRow(
                isBetaMode = state.isBetaMode,
                modifier = Modifier.padding(vertical = 2.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = state.fiatValue.orMaskWithStars(isBalanceHidden).resolveReference(),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                    modifier = Modifier.testTag(TokenDetailsScreenTestTags.STAKING_FIAT_AMOUNT),
                )
                Text(
                    text = StringsSigns.DOT,
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.primary,
                    modifier = Modifier.testTag(TokenDetailsScreenTestTags.STAKING_DOT),
                )
                Text(
                    text = state.cryptoValue.orMaskWithStars(isBalanceHidden).resolveReference(),
                    style = TangemTheme.typography.body2,
                    color = TangemTheme.colors3.text.secondary,
                    modifier = Modifier.testTag(TokenDetailsScreenTestTags.STAKING_TOKEN_AMOUNT),
                )
            }
            if (state.rewardValue != TextReference.EMPTY) {
                Text(
                    text = state.rewardValue.orMaskWithStars(isBalanceHidden).resolveReference(),
                    style = TangemTheme.typography.caption2,
                    color = TangemTheme.colors3.text.secondary,
                    modifier = Modifier.testTag(TokenDetailsScreenTestTags.STAKING_REWARD_VALUE),
                )
            }
        }
        Icon(
            painter = painterResource(id = CoreUiR.drawable.ic_chevron_right_24),
            contentDescription = null,
            tint = TangemTheme.colors3.icon.secondary,
            modifier = Modifier.testTag(TokenDetailsScreenTestTags.STAKING_CHEVRON_ICON),
        )
    }
}

@Composable
private fun StakingBalanceTitleRow(isBetaMode: Boolean, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Text(
            text = stringResourceSafe(R.string.staking_native),
            style = TangemTheme.typography.subtitle2,
            color = TangemTheme.colors3.text.secondary,
        )
        if (isBetaMode) {
            Text(
                text = StringsSigns.DOT,
                style = TangemTheme.typography.subtitle2,
                color = TangemTheme.colors3.text.secondary,
            )
            Text(
                text = stringResourceSafe(R.string.beta_mode_warning_title),
                style = TangemTheme.typography.subtitle2,
                color = TangemTheme.colors3.text.secondary,
            )
        }
    }
}

// region Preview
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun StakingBalanceBlock_Preview(
    @PreviewParameter(StakingBalanceBlockPreviewProvider::class) data: StakingBlockUM.Staked,
) {
    TangemThemePreview {
        StakingBalanceBlock(
            state = data,
            isBalanceHidden = false,
            modifier = Modifier.padding(16.dp),
        )
    }
}

private class StakingBalanceBlockPreviewProvider : PreviewParameterProvider<StakingBlockUM.Staked> {
    override val values: Sequence<StakingBlockUM.Staked>
        get() = sequenceOf(stakingBalanceBlock)
}
// endregion