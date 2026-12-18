package com.tangem.features.earn.impl.info.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.containers.pullToRefresh.PullToRefreshConfig
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.ImageReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_arrow_refresh_20
import com.tangem.core.ui.res.generated.icons.ic_lightning_20
import com.tangem.features.earn.api.ui.EarnRowUM
import com.tangem.features.earn.impl.info.ui.state.EarnInfoTab
import com.tangem.features.earn.impl.info.ui.state.EarnInfoUM
import com.tangem.features.earn.impl.picker.ui.state.EarnBenefitUM
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import com.tangem.core.ui.R as CoreUiR

internal object EarnInfoPreviewData {

    fun full(): EarnInfoUM = EarnInfoUM(
        title = stringReference("Lending on Aave"),
        subtitle = stringReference("Ethereum in Mainnet"),
        balanceFiat = stringReference("\$5,200.52"),
        balanceCrypto = stringReference("ETH 1.482"),
        earned = stringReference("Earned $12.40"),
        rewards = null,
        tabs = EarnInfoTab.entries.toImmutableList(),
        myFunds = EarnInfoUM.MyFundsUM(
            provider = stringReference("Aave"),
            providerIcon = ImageReference.Res(CoreUiR.drawable.ic_aave_36),
            description = stringReference(
                "Your ETH is supplied to Aave and is earning interest. Your balance grows automatically, with no " +
                    "action needed. Withdraw anytime, subject to available Aave liquidity.",
            ),
            rows = persistentListOf(
                row(label = "Total balance", value = "ETH 1.482", hasInfo = true),
                row(label = "Available balance", value = "ETH 1.482", hasInfo = true),
            ),
            onHowItWorksClick = {},
        ),
        benefits = persistentListOf(
            EarnBenefitUM(
                icon = TangemIconUM.Icon(Icons.ic_lightning_20),
                title = stringReference("No lock-ups."),
                description = stringReference("Send, swap, or sell your funds instantly, anytime you want"),
            ),
            EarnBenefitUM(
                icon = TangemIconUM.Icon(Icons.ic_arrow_refresh_20),
                title = stringReference("Withdraw anytime."),
                description = stringReference("Aave's deep liquidity means your ETH is available on demand"),
            ),
        ),
        details = persistentListOf(
            row(label = "Risk", value = "Low", hasInfo = true),
            row(label = "Protocol", value = "Aave", isLink = true),
            row(label = "Withdrawals", value = "Usually instant", hasInfo = true),
            row(label = "Performance fee", value = "15% of yield", hasInfo = true),
        ),
        secondary = persistentListOf(button(text = "Withdraw", variant = TangemButton.Variant.Secondary)),
        primary = button(text = "Add funds", variant = TangemButton.Variant.Primary),
        onClose = {},
    )

    fun withoutBenefitsAndDetails(): EarnInfoUM = full().copy(
        tabs = persistentListOf(EarnInfoTab.MyFunds),
        benefits = persistentListOf(),
        details = persistentListOf(),
    )

    fun stale(): EarnInfoUM = full().copy(
        secondary = persistentListOf(
            button(text = "Withdraw", variant = TangemButton.Variant.Secondary, isDimmed = true),
        ),
        primary = button(text = "Add funds", variant = TangemButton.Variant.Primary, isDimmed = true),
    )

    fun withRewards(): EarnInfoUM = full().copy(
        rewards = EarnInfoUM.RewardsUM(
            title = resourceReference(R.string.yield_module_rewards_banner_title, wrappedList("\$30")),
            description = resourceReference(R.string.yield_module_rewards_banner_subtitle),
            claim = button(text = "Claim", variant = TangemButton.Variant.Primary, size = TangemButton.Size.X9),
        ),
    )

    fun strategyLocked(): EarnInfoUM = full().copy(
        title = stringReference("Enhanced Yield Vault"),
        subtitle = stringReference("Ethereum in Ethereum"),
        tabs = persistentListOf(),
        strategyDescription = stringReference(
            "Earn variable yield on ETH through a self-custodial, on-chain vault curated by Gauntlet.",
        ),
        details = persistentListOf(
            row(label = "Risk", value = "Medium", hasInfo = true),
            row(label = "Curator", value = "Gauntlet", isLink = true),
            row(label = "Withdrawals", value = "Expected within 72 hours", hasInfo = true),
        ),
        secondary = persistentListOf(
            button(text = "Withdraw", variant = TangemButton.Variant.Secondary, isDimmed = true),
        ),
        footerNotice = stringReference(
            "Withdrawals are locked for 1 hour after each deposit.\nApproximate time: 56 min.",
        ),
    )

    private fun row(label: String, value: String, hasInfo: Boolean = false, isLink: Boolean = false): EarnRowUM {
        val noop: () -> Unit = {}

        return EarnRowUM(
            label = stringReference(label),
            value = stringReference(value),
            onInfoClick = noop.takeIf { hasInfo },
            onValueClick = noop.takeIf { isLink },
        )
    }

    private fun button(
        text: String,
        variant: TangemButton.Variant,
        size: TangemButton.Size = TangemButton.Size.X12,
        isDimmed: Boolean = false,
    ) = TangemButtonUM(
        text = stringReference(text),
        isDimmed = isDimmed,
        variant = variant,
        size = size,
        onClick = {},
    )
}

@Composable
private fun ChartPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .background(color = TangemTheme.colors3.bg.secondary, shape = RoundedCornerShape(24.dp)),
    )
}

@Composable
private fun PreviewContent(state: EarnInfoUM, chart: (@Composable () -> Unit)? = { ChartPlaceholder() }) {
    TangemThemePreviewRedesign {
        EarnInfoContent(
            state = state,
            chart = chart,
            pullToRefresh = PullToRefreshConfig(isRefreshing = false, onRefresh = {}),
        )
    }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnInfoContentFullPreview() {
    PreviewContent(state = EarnInfoPreviewData.full())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnInfoContentWithoutBenefitsAndDetailsPreview() {
    PreviewContent(state = EarnInfoPreviewData.withoutBenefitsAndDetails(), chart = null)
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnInfoContentStalePreview() {
    PreviewContent(state = EarnInfoPreviewData.stale())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnInfoContentRewardsPreview() {
    PreviewContent(state = EarnInfoPreviewData.withRewards())
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun EarnInfoContentStrategyLockedPreview() {
    PreviewContent(state = EarnInfoPreviewData.strategyLocked())
}