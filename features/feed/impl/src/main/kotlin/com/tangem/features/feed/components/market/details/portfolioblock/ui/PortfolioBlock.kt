package com.tangem.features.feed.components.market.details.portfolioblock.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.components.SpacerW
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds.row.TangemRowContainer
import com.tangem.core.ui.ds.row.TangemRowLayoutId
import com.tangem.core.ui.ds2.button.TangemButton
import com.tangem.core.ui.ds2.fade.TangemFade
import com.tangem.core.ui.ds2.footer.TangemFooter
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.ds2.row.TangemRow
import com.tangem.core.ui.ds2.row.TangemRowText
import com.tangem.core.ui.ds2.row.TangemRowTextRole
import com.tangem.core.ui.ds2.row.TangemRowVerticalAlignment
import com.tangem.core.ui.ds2.surface.TangemSurface
import com.tangem.core.ui.extensions.*
import com.tangem.core.ui.haptic.TangemHapticEffect
import com.tangem.core.ui.res.LocalHapticManager
import com.tangem.core.ui.res.LocalWindowSize
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.feed.components.market.details.portfolioblock.ui.state.PortfolioBlockUM
import com.tangem.core.ui.R as CoreUiR

@Composable
internal fun PortfolioBlock(state: PortfolioBlockUM, modifier: Modifier = Modifier) {
    val screenHeightPx = with(LocalDensity.current) { LocalWindowSize.current.height.toPx() }

    val footerState = state.takeIf { it is PortfolioBlockUM.GetToken || it is PortfolioBlockUM.Funded }
    val isFloatingCardShown = state !is PortfolioBlockUM.Hidden && footerState == null

    Box(modifier = modifier) {
        AnimatedVisibility(
            modifier = Modifier.align(Alignment.BottomCenter),
            visible = footerState != null,
            enter = fadeIn(animationSpec = tween(durationMillis = 300)),
            exit = fadeOut(animationSpec = tween(durationMillis = 300)),
        ) {
            rememberLastNonNull(footerState)?.let { GetAndSwapFooter(state = it) }
        }

        AnimatedVisibility(
            modifier = Modifier.matchParentSize(),
            visible = isFloatingCardShown,
            enter = fadeIn(animationSpec = tween(durationMillis = 300)),
        ) {
            TangemFade(
                variant = TangemFade.Variant.Hard,
                position = TangemFade.Position.Bottom,
                modifier = Modifier.fillMaxSize(),
            )
        }

        AnimatedVisibility(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(top = 16.dp),
            visible = isFloatingCardShown,
            enter = fadeIn(animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)),
            exit = fadeOut(animationSpec = tween(durationMillis = 300)),
        ) {
            val slideOffset by transition.animateFloat(
                transitionSpec = {
                    tween(
                        durationMillis = 600,
                        easing = CubicBezierEasing(a = 0.83f, b = 0f, c = 0.17f, d = 1f),
                    )
                },
                label = "slideOffset",
            ) { enterExitState ->
                when (enterExitState) {
                    EnterExitState.PreEnter -> screenHeightPx
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> 0f
                }
            }

            Box(modifier = Modifier.graphicsLayer { translationY = slideOffset }) {
                when (state) {
                    is PortfolioBlockUM.AddToken -> AddTokenBlock(state)
                    is PortfolioBlockUM.Content -> ContentBlock(state)
                    is PortfolioBlockUM.Unsupported -> UnsupportedTokenBlock(state.tokenIcon)
                    is PortfolioBlockUM.Hidden,
                    is PortfolioBlockUM.GetToken,
                    is PortfolioBlockUM.Funded,
                    -> Unit
                }
            }
        }
    }
}

@Composable
private fun ContentBlock(state: PortfolioBlockUM.Content, modifier: Modifier = Modifier) {
    val hapticManager = LocalHapticManager.current
    FloatingCard(modifier = modifier) {
        TangemRowContainer(modifier = Modifier.clickableSingle(onClick = state.onRowClick)) {
            Text(
                modifier = Modifier.layoutId(TangemRowLayoutId.START_TOP),
                text = state.totalBalance.orMaskWithStars(state.isBalanceHidden).resolveAnnotatedReference(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = TangemTheme.colors3.text.primary,
                style = TangemTheme.typography2.bodyMedium16,
            )

            Text(
                modifier = Modifier.layoutId(TangemRowLayoutId.START_BOTTOM),
                text = stringResourceSafe(R.string.markets_portfolio_block_subtitle),
                style = TangemTheme.typography2.captionMedium12,
                color = TangemTheme.colors3.text.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            TangemButton(
                modifier = Modifier.layoutId(TangemRowLayoutId.END_TOP),
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X9,
                iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_arrow_down_20),
                text = resourceReference(R.string.common_add_funds),
                onClick = {
                    hapticManager.perform(TangemHapticEffect.View.ContextClick)
                    state.onAddFundsClick()
                },
            )

            TangemButton(
                modifier = Modifier
                    .layoutId(TangemRowLayoutId.TAIL)
                    .padding(start = 12.dp),
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X9,
                iconStart = TangemIconUM.Icon(iconRes = CoreUiR.drawable.ic_arrow_expand_24),
                onClick = {
                    hapticManager.perform(TangemHapticEffect.View.ContextClick)
                    state.onRowClick()
                },
            )
        }
    }
}

@Composable
private fun GetAndSwapFooter(state: PortfolioBlockUM, modifier: Modifier = Modifier) {
    val getToken = state as? PortfolioBlockUM.GetToken
    val funded = state as? PortfolioBlockUM.Funded
    val displayedGetToken = rememberLastNonNull(getToken)
    val hapticManager = LocalHapticManager.current

    TangemFooter(
        modifier = modifier,
        followsKeyboard = false,
        extraTop = funded?.let { { FundedRow(state = it) } },
    ) {
        AnimatedVisibility(
            visible = getToken != null,
            enter = fadeIn(animationSpec = tween(durationMillis = 300)) + expandVertically(),
            exit = fadeOut(animationSpec = tween(durationMillis = 300)) + shrinkVertically(),
        ) {
            if (displayedGetToken != null) {
                TangemButton(
                    modifier = Modifier.fillMaxWidth(),
                    variant = TangemButton.Variant.Primary,
                    size = TangemButton.Size.X12,
                    text = resourceReference(
                        R.string.markets_portfolio_block_get_token,
                        wrappedList(displayedGetToken.tokenName),
                    ),
                    onClick = {
                        hapticManager.perform(TangemHapticEffect.View.ContextClick)
                        displayedGetToken.onClick()
                    },
                )
            }
        }
    }
}

@Composable
private fun FundedRow(state: PortfolioBlockUM.Funded, modifier: Modifier = Modifier) {
    val hapticManager = LocalHapticManager.current

    TangemSurface(
        modifier = modifier.fillMaxWidth(),
        isMaterial = true,
        shape = CircleShape,
        onClick = state.onRowClick,
    ) {
        TangemRow(
            verticalAlignment = TangemRowVerticalAlignment.Center,
            titleSlot = {
                TangemRowText(
                    text = state.totalBalance.orMaskWithStars(state.isBalanceHidden).resolveAnnotatedReference(),
                    role = TangemRowTextRole.Title,
                )
            },
            subtitleSlot = {
                TangemRowText(
                    text = resourceReference(R.string.markets_portfolio_block_subtitle),
                    role = TangemRowTextRole.Subtitle,
                )
            },
            endSlot = {
                TangemButton(
                    variant = TangemButton.Variant.Primary,
                    size = TangemButton.Size.X9,
                    text = when (state.action) {
                        is PortfolioBlockUM.FundedAction.Swap -> resourceReference(R.string.common_swap)
                        is PortfolioBlockUM.FundedAction.AddFunds -> resourceReference(R.string.common_add_funds)
                    },
                    onClick = {
                        hapticManager.perform(TangemHapticEffect.View.ContextClick)
                        state.action.onClick()
                    },
                )
            },
        )
    }
}

@Composable
private fun AddTokenBlock(state: PortfolioBlockUM.AddToken, modifier: Modifier = Modifier) {
    val hapticManager = LocalHapticManager.current
    FloatingCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .padding(
                    vertical = 12.dp,
                    horizontal = 16.dp,
                )
                .clickableSingle(onClick = state.onAddClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CurrencyIcon(
                state = state.tokenIcon,
                iconSize = 40.dp,
            )

            SpacerW(8.dp)

            Text(
                text = formatAnnotatedWithBoldColor(
                    rawString = stringResourceSafe(R.string.markets_portfolio_block_add_token_title),
                    boldColor = TangemTheme.colors3.text.primary,
                ),
                style = TangemTheme.typography2.captionMedium12,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )

            SpacerW(8.dp)

            TangemButton(
                variant = TangemButton.Variant.Secondary,
                size = TangemButton.Size.X9,
                text = resourceReference(R.string.common_add),
                onClick = {
                    hapticManager.perform(TangemHapticEffect.View.ContextClick)
                    state.onAddClick()
                },
            )
        }
    }
}

@Composable
private fun UnsupportedTokenBlock(icon: CurrencyIconState, modifier: Modifier = Modifier) {
    FloatingCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .padding(
                    vertical = 12.dp,
                    horizontal = 16.dp,
                )
                .clickableSingle(onClick = {}), // just intercept
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CurrencyIcon(
                state = icon,
                iconSize = 40.dp,
            )

            SpacerW(8.dp)

            Text(
                text = formatAnnotatedWithBoldColor(
                    rawString = stringResourceSafe(R.string.markets_portfolio_block_token_unsupported),
                    boldColor = TangemTheme.colors3.text.primary,
                ),
                style = TangemTheme.typography2.captionMedium12,
                color = TangemTheme.colors3.text.secondary,
                modifier = Modifier.weight(1f),
                maxLines = 2,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloatingCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .navigationBarsPadding()
            .fillMaxWidth()
            .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
            .padding(
                start = 16.dp,
                end = 16.dp,
                bottom = 8.dp,
            )
            .clip(RoundedCornerShape(size = 20.dp))
            .background(
                color = TangemTheme.colors3.bg.secondary,
                shape = RoundedCornerShape(size = 20.dp),
            ),
    ) {
        content()
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ContentPreview() {
    TangemThemePreviewRedesign {
        PortfolioBlock(
            state = PortfolioBlockUM.Content(
                totalBalance = stringReference("$1,234.56"),
                tokensInPortfolioCount = 3,
                tokenIcon = previewCoinIcon,
                tokenName = "Bitcoin",
                tokenSymbol = "BTC",
                isBalanceHidden = false,
                onRowClick = {},
                onAddFundsClick = {},
            ),
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AddTokenPreview() {
    TangemThemePreviewRedesign {
        PortfolioBlock(
            state = PortfolioBlockUM.AddToken(
                tokenIcon = previewCoinIcon,
                onAddClick = {},
            ),
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun GetTokenPreview() {
    TangemThemePreviewRedesign {
        PortfolioBlock(state = PortfolioBlockUM.GetToken(tokenName = "Bitcoin", onClick = {}))
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SwapPreview() {
    TangemThemePreviewRedesign {
        PortfolioBlock(
            state = PortfolioBlockUM.Funded(
                totalBalance = stringReference("$10,175.86"),
                isBalanceHidden = false,
                onRowClick = {},
                action = PortfolioBlockUM.FundedAction.Swap(onClick = {}),
            ),
        )
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FundedAddFundsPreview() {
    TangemThemePreviewRedesign {
        PortfolioBlock(
            state = PortfolioBlockUM.Funded(
                totalBalance = stringReference("$10,175.86"),
                isBalanceHidden = false,
                onRowClick = {},
                action = PortfolioBlockUM.FundedAction.AddFunds(onClick = {}),
            ),
        )
    }
}

private val previewCoinIcon
    get() = CurrencyIconState.CoinIcon(
        url = null,
        fallbackResId = com.tangem.core.ui.R.drawable.img_polygon_22,
        isGrayscale = false,
        shouldShowCustomBadge = false,
    )