package com.tangem.feature.wallet.presentation.wallet.ui.components.common

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.SpacerH
import com.tangem.core.ui.components.TextShimmer
import com.tangem.core.ui.components.text.applyBladeBrush
import com.tangem.core.ui.ds2.button.ActionButtons
import com.tangem.core.ui.ds2.button.TangemButtonUM
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds.placeholder.TextPlaceholder
import com.tangem.core.ui.ds2.topnavigation.collapsing.TangemCollapsingAppBarBehavior
import com.tangem.core.ui.ds2.topnavigation.collapsing.rememberTangemExitUntilCollapsedScrollBehavior
import com.tangem.core.ui.ds2.topnavigation.collapsing.snapToExitUntilCollapsed
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_unlock_16_filled
import com.tangem.core.ui.test.MainScreenTestTags
import com.tangem.feature.wallet.impl.R
import com.tangem.feature.wallet.presentation.preview.WalletBalancePreview
import com.tangem.feature.wallet.presentation.preview.WalletPreviewData
import com.tangem.feature.wallet.presentation.wallet.state.model.PermanentUpgradeBannerUM
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletAdditionalInfo
import com.tangem.feature.wallet.presentation.wallet.state.model.WalletBalanceUM
import com.tangem.utils.StringsSigns
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

private const val MIN_SCALE = 0.75f
private const val MAX_SCALE = 1f
private val PERMANENT_UPGRADE_BANNER_MARGIN = 16.dp
private val PERMANENT_UPGRADE_BANNER_BOTTOM_SPACING = 8.dp

@Composable
internal fun WalletBalance(
    walletBalanceUM: WalletBalanceUM,
    behavior: TangemCollapsingAppBarBehavior,
    buttons: ImmutableList<TangemButtonUM>,
    isBalanceHidden: Boolean,
    modifier: Modifier = Modifier,
    permanentUpgradeBannerUM: PermanentUpgradeBannerUM? = null,
    onSubtitleBottomChange: (Dp) -> Unit = {},
) {
    val collapsedFraction = behavior.state.collapsedFraction
    val alpha = 1f - collapsedFraction
    val scale = alpha.coerceIn(MIN_SCALE, MAX_SCALE)
    val density = LocalDensity.current
    val hapticManager = LocalHapticManager.current
    val hapticButtons = remember(buttons, hapticManager) {
        buttons.map { button ->
            button.copy(
                onClick = {
                    hapticManager.perform(TangemHapticEffect.View.ContextClick)
                    button.onClick()
                },
            )
        }.toImmutableList()
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .testTag(MainScreenTestTags.WALLET_LIST_ITEM)
            .alpha(alpha)
            .scale(scale)
            .snapToExitUntilCollapsed(behavior)
            .fillMaxWidth()
            .padding(top = 64.dp)
            .statusBarsPadding(),
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 58.dp),
        ) {
            if (permanentUpgradeBannerUM != null) {
                PermanentUpgradeBanner(permanentUpgradeBannerUM)
            }
            Balance(
                walletBalanceUM = walletBalanceUM,
                isBalanceHidden = isBalanceHidden,
            )
            SpacerH(12.dp)
            Box(
                modifier = Modifier.onGloballyPositioned { coordinates ->
                    val rawBottomPx = coordinates.boundsInRoot().bottom
                    if (rawBottomPx <= 0f) return@onGloballyPositioned
                    onSubtitleBottomChange(with(density) { rawBottomPx.toDp() })
                },
            ) {
                SubtitleRow(walletBalanceUM = walletBalanceUM)
            }
        }
        SpacerH(8.dp)
        ActionButtons(buttons = hapticButtons, modifier = Modifier.fillMaxWidth())
        SpacerH(24.dp)
    }
}

/**
 * Drawn in the top padding of the balance block rather than in its layout, so the balance and the action buttons stay
 * where they are whether the banner is shown or not.
 */
@Composable
private fun PermanentUpgradeBanner(permanentUpgradeBannerUM: PermanentUpgradeBannerUM) {
    val bannerMarginPx = with(LocalDensity.current) { PERMANENT_UPGRADE_BANNER_MARGIN.roundToPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                val maxBannerWidth = (constraints.maxWidth - 2 * bannerMarginPx).coerceAtLeast(0)
                val placeable = measurable.measure(Constraints(maxWidth = maxBannerWidth))

                layout(width = constraints.maxWidth, height = 0) {
                    placeable.place(
                        x = (constraints.maxWidth - placeable.width) / 2,
                        y = -placeable.height - PERMANENT_UPGRADE_BANNER_BOTTOM_SPACING.roundToPx(),
                    )
                }
            },
    ) {
        TangemBadge(
            text = resourceReference(R.string.hw_upgrade_to_cold_badge),
            variant = TangemBadge.Variant.Outline,
            status = TangemBadge.Status.Neutral,
            size = TangemBadge.Size.X6,
            iconStart = TangemIconUM.Icon(imageVector = Icons.ic_unlock_16_filled),
            iconTint = TangemTheme.colors3.icon.accent.blue,
            onClick = permanentUpgradeBannerUM.onClick,
            modifier = Modifier.testTag(MainScreenTestTags.PERMANENT_UPGRADE_BANNER),
        )
    }
}

@Composable
private fun SubtitleRow(walletBalanceUM: WalletBalanceUM, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = walletBalanceUM.additionalInfo?.content,
        contentKey = { content ->
            when (content) {
                is WalletAdditionalInfo.Content.SyncProgress -> WalletAdditionalInfo.Content.SyncProgress::class
                else -> content
            }
        },
        label = "Update subtitle",
        modifier = modifier,
        transitionSpec = {
            fadeIn(animationSpec = tween(durationMillis = 220, delayMillis = 90)) togetherWith
                fadeOut(animationSpec = tween(durationMillis = 90))
        },
    ) { content ->
        when (content) {
            is WalletAdditionalInfo.Content.SyncProgress -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = resourceReference(
                            id = R.string.initial_wallet_sync_restore_progress,
                            formatArgs = wrappedList(content.progressPercent),
                        ).resolveReference(),
                        style = TangemTheme.typography3.subheading.medium,
                        color = TangemTheme.colors3.text.secondary,
                        modifier = Modifier.testTag(MainScreenTestTags.SYNC_PROGRESS_TEXT),
                    )
                    CircularProgressIndicator(
                        modifier = Modifier.size(19.dp),
                        color = TangemTheme.colors3.icon.secondary,
                        strokeWidth = 2.dp,
                    )
                }
            }
            else -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = walletBalanceUM.name,
                        style = TangemTheme.typography3.subheading.medium,
                        color = TangemTheme.colors3.text.secondary,
                        modifier = Modifier.testTag(MainScreenTestTags.CARD_TITLE),
                    )
                    TangemDeviceIcon(
                        state = walletBalanceUM.deviceIcon,
                        modifier = Modifier.testTag(MainScreenTestTags.CARD_IMAGE),
                    )
                }
            }
        }
    }
}

@Composable
private fun Balance(walletBalanceUM: WalletBalanceUM, isBalanceHidden: Boolean, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = walletBalanceUM,
        contentKey = { it::class },
        label = "Update the balance",
        modifier = modifier.testTag(MainScreenTestTags.WALLET_BALANCE),
        transitionSpec = {
            fadeIn(animationSpec = tween(durationMillis = 220, delayMillis = 90)) togetherWith
                fadeOut(animationSpec = tween(durationMillis = 90))
        },
    ) { balanceUM ->
        when (balanceUM) {
            is WalletBalanceUM.Content -> Text(
                text = balanceUM.balance.orMaskWithStars(isBalanceHidden).resolveAnnotatedReference(),
                style = TangemTheme.typography3.display.medium.applyBladeBrush(
                    isEnabled = balanceUM.isBalanceFlickering,
                    textColor = TangemTheme.colors3.text.primary,
                ),
                color = TangemTheme.colors3.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = TangemTheme.typography3.body.medium.fontSize,
                    maxFontSize = TangemTheme.typography3.display.medium.fontSize,
                ),
            )
            is WalletBalanceUM.Error -> Text(
                text = StringsSigns.DASH_SIGN,
                style = TangemTheme.typography3.display.medium,
                color = TangemTheme.colors3.text.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = TangemTheme.typography3.body.medium.fontSize,
                    maxFontSize = TangemTheme.typography3.display.medium.fontSize,
                ),
            )
            is WalletBalanceUM.Loading -> TextShimmer(
                text = "123456",
                style = TangemTheme.typography3.display.medium,
                radius = 100.dp,
                modifier = Modifier.testTag(MainScreenTestTags.WALLET_BALANCE_SHIMMER),
            )
            is WalletBalanceUM.Empty -> TextPlaceholder(
                textStyle = TangemTheme.typography3.display.medium,
                width = 200.dp,
            )
        }
    }
}

// region Preview
@Composable
@Preview(showBackground = true, widthDp = 360)
@Preview(showBackground = true, widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES)
private fun WalletBalance_Preview(
    @PreviewParameter(WalletBalancePreviewProvider::class)
    params: WalletBalancePreviewData,
) {
    TangemThemePreviewRedesign {
        WalletBalance(
            walletBalanceUM = params.walletBalanceUM,
            behavior = rememberTangemExitUntilCollapsedScrollBehavior(),
            buttons = params.actionsList,
            isBalanceHidden = false,
            permanentUpgradeBannerUM = params.permanentUpgradeBannerUM,
            modifier = Modifier.background(TangemTheme.colors3.bg.secondary),
        )
    }
}

private data class WalletBalancePreviewData(
    val walletBalanceUM: WalletBalanceUM,
    val actionsList: ImmutableList<TangemButtonUM>,
    val permanentUpgradeBannerUM: PermanentUpgradeBannerUM? = null,
)

private class WalletBalancePreviewProvider : PreviewParameterProvider<WalletBalancePreviewData> {
    override val values: Sequence<WalletBalancePreviewData>
        get() = sequenceOf(
            WalletBalancePreviewData(WalletBalancePreview.content, WalletPreviewData.actionButtons),
            WalletBalancePreviewData(
                walletBalanceUM = WalletBalancePreview.content,
                actionsList = WalletPreviewData.actionButtons,
                permanentUpgradeBannerUM = PermanentUpgradeBannerUM(onClick = {}),
            ),
            WalletBalancePreviewData(WalletBalancePreview.syncProgress, WalletPreviewData.actionButtons),
            WalletBalancePreviewData(WalletBalancePreview.hiddenBalanceContent, WalletPreviewData.actionButtons),
            WalletBalancePreviewData(WalletBalancePreview.loading, WalletPreviewData.disabledActionButtons),
            WalletBalancePreviewData(WalletBalancePreview.error, WalletPreviewData.disabledActionButtons),
            WalletBalancePreviewData(WalletBalancePreview.empty, WalletPreviewData.disabledActionButtons),
        )
}
// endregion