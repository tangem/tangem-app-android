package com.tangem.features.commonfeatures.impl.tokenactions.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import com.tangem.common.ui.account.getUiColor
import com.tangem.common.ui.markets.action.QuickActionUM
import com.tangem.common.ui.markets.action.QuickActions
import com.tangem.common.ui.tokenaction.TokenActionRow
import com.tangem.core.ui.R
import com.tangem.core.ui.components.SpacerH16
import com.tangem.core.ui.components.SpacerH24
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.components.token.state.TokenItemState
import com.tangem.core.ui.ds.image.DeviceIconUM
import com.tangem.core.ui.ds.image.TangemDeviceIcon
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.format.bigdecimal.fiat
import com.tangem.core.ui.format.bigdecimal.formatStyled
import com.tangem.core.ui.format.bigdecimal.price
import com.tangem.core.ui.res.TangemColorPalette
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.test.TokenActionsTestTags
import com.tangem.features.commonfeatures.impl.tokenactions.ui.state.PortfolioBadgeUM
import com.tangem.features.commonfeatures.impl.tokenactions.ui.state.TokenActionsUM
import kotlinx.collections.immutable.persistentListOf
import java.math.BigDecimal
import java.util.UUID
import com.tangem.core.res.R as CoreResR

@Composable
internal fun TokenActionsContentV2(state: TokenActionsUM, modifier: Modifier = Modifier) {
    if (state.isCompact) {
        CompactLayout(state, modifier)
    } else {
        FullLayout(state, modifier)
    }
}

@Composable
private fun CompactLayout(state: TokenActionsUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        RegionRestrictionBanner(state.regionRestriction)
        QuickActionsList(state)
        SpacerH24()
        BottomActionButton(state.bottomActionText, state.onBottomActionClick)
    }
}

@Composable
private fun FullLayout(state: TokenActionsUM, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            TokenHeader(
                addedToken = state.token,
                portfolioBadge = state.portfolioBadge,
                isBalanceHidden = state.isBalancesHidden,
            )
        }
        RegionRestrictionBanner(state.regionRestriction)
        QuickActionsList(state = state, modifier = Modifier.padding(vertical = 8.dp))
        SpacerH16()
        BottomActionButton(state.bottomActionText, state.onBottomActionClick)
    }
}

@Composable
private fun RegionRestrictionBanner(state: TangemMessageBanner.State?, modifier: Modifier = Modifier) {
    state ?: return

    TangemMessageBanner(
        state = state,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun QuickActionsList(state: TokenActionsUM, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.quickActions.actions.fastForEach { actionUM ->
            key(actionUM.title) {
                val transitionState = remember {
                    MutableTransitionState(initialState = false).apply { targetState = true }
                }
                AnimatedVisibility(
                    visibleState = transitionState,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    val actionModifier = when (actionUM) {
                        is QuickActionUM.V1.Buy, is QuickActionUM.V2.Buy ->
                            Modifier.testTag(TokenActionsTestTags.BUY_ACTION)
                        else -> Modifier
                    }
                    val isEnabled = actionUM !in state.quickActions.disabledActions
                    TokenActionRow(
                        modifier = actionModifier,
                        iconRes = actionUM.icon,
                        title = actionUM.title,
                        description = actionUM.description,
                        isEnabled = isEnabled,
                        onClick = { state.quickActions.onQuickActionClick(actionUM) }.takeIf { isEnabled },
                        onLongClick = { state.quickActions.onQuickActionLongClick(actionUM) }
                            .takeIf { actionUM.isLongClickAvailable && isEnabled },
                    )
                }
            }
        }
    }
}

@Composable
private fun TokenHeader(
    addedToken: TokenItemState,
    isBalanceHidden: Boolean,
    portfolioBadge: PortfolioBadgeUM,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(40.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            CurrencyIcon(
                state = addedToken.iconState,
                iconSize = 70.dp,
                networkBadgeSize = 24.dp,
            )
            TokenAmounts(addedToken = addedToken, isBalanceHidden = isBalanceHidden)
        }

        when (portfolioBadge) {
            is PortfolioBadgeUM.None -> Unit
            is PortfolioBadgeUM.Account -> TangemBadge(
                badgeUM = portfolioBadge.badge,
                iconTint = portfolioBadge.iconColor.getUiColor(),
            )
            is PortfolioBadgeUM.Wallet -> WalletPortfolioRow(
                name = portfolioBadge.name,
                deviceIcon = portfolioBadge.deviceIcon,
            )
        }
    }
}

@Composable
private fun TokenAmounts(addedToken: TokenItemState, isBalanceHidden: Boolean) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val fiat = addedToken.fiatAmountState
        if (fiat is TokenItemState.FiatAmountState.AnnotatedContent) {
            Text(
                text = fiat.text.orMaskWithStars(isBalanceHidden).resolveAnnotatedReference(),
                style = TangemTheme.typography2.titleRegular44,
                color = TangemTheme.colors3.text.primary,
            )
        }

        val cryptoAmount = addedToken.subtitle2State
        if (cryptoAmount is TokenItemState.Subtitle2State.TextContent) {
            Box(
                modifier = Modifier.heightIn(min = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cryptoAmount.text.orMaskWithStars(isBalanceHidden),
                    style = TangemTheme.typography2.bodyMedium16,
                    color = TangemTheme.colors3.text.secondary,
                )
            }
        }
    }
}

@Composable
private fun WalletPortfolioRow(name: TextReference, deviceIcon: DeviceIconUM, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .heightIn(24.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(TangemTheme.colors3.bg.tertiary)
            .padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = name.resolveReference(),
            style = TangemTheme.typography2.captionSemibold12,
            color = TangemTheme.colors3.text.secondary,
            maxLines = 1,
        )
        TangemDeviceIcon(
            state = deviceIcon,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun BottomActionButton(bottomActionText: TextReference?, onBottomActionClick: () -> Unit) {
    if (bottomActionText != null) {
        TangemButton(
            modifier = Modifier.fillMaxWidth(),
            variant = TangemButton.Variant.Secondary,
            size = TangemButton.Size.X12,
            text = bottomActionText,
            onClick = onBottomActionClick,
        )
        SpacerH16()
    }
}

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun Preview(@PreviewParameter(TokenActionsContentPreviewProviderV2::class) state: TokenActionsUM) {
    TangemThemePreviewRedesign {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(TangemTheme.colors3.bg.primary)
                .padding(horizontal = 16.dp),
        ) {
            TokenActionsContentV2(
                state = state,
            )
        }
    }
}

private class TokenActionsContentPreviewProviderV2 : PreviewParameterProvider<TokenActionsUM> {
    private val tokenState
        get() = TokenItemState.Content(
            id = UUID.randomUUID().toString(),
            iconState = CurrencyIconState.TokenIcon(
                url = null,
                topBadgeIconResId = R.drawable.img_eth_22,
                fallbackTint = TangemColorPalette.Black,
                fallbackBackground = TangemColorPalette.Meadow,
                isGrayscale = false,
                shouldShowCustomBadge = false,
            ),
            titleState = TokenItemState.TitleState.Content(
                text = stringReference(value = "Tether"),
            ),
            fiatAmountState = TokenItemState.FiatAmountState.AnnotatedContent(
                text = BigDecimal.ONE.formatStyled {
                    fiat(
                        fiatCurrencyCode = "USD",
                        fiatCurrencySymbol = "$",
                        spanStyleReference = { SpanStyle(color = TangemTheme.colors3.text.secondary) },
                    ).price()
                },
            ),
            subtitle2State = TokenItemState.Subtitle2State.TextContent(
                "1.01 USDT",
            ),
            subtitleState = TokenItemState.SubtitleState.TextContent(value = stringReference("USDT")),
            onItemClick = {},
            onItemLongClick = {},
        )

    override val values: Sequence<TokenActionsUM>
        get() = sequenceOf(
            TokenActionsUM(
                quickActions = QuickActions(
                    actions = persistentListOf(
                        QuickActionUM.V2.Buy,
                        QuickActionUM.V2.Exchange(shouldShowBadge = true),
                        QuickActionUM.V2.Receive,
                    ),
                    onQuickActionClick = {},
                    onQuickActionLongClick = {},
                ),
                token = tokenState,
                bottomActionText = resourceReference(CoreResR.string.common_later),
                onBottomActionClick = {},
                portfolioBadge = PortfolioBadgeUM.Wallet(
                    name = stringReference("Wallet 2"),
                    deviceIcon = DeviceIconUM.Stub(cardsCount = 2),
                ),
            ),
        )
}