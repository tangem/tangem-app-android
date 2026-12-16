package com.tangem.core.ui.components.currency.icon

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.CircleShimmer
import com.tangem.core.ui.extensions.conditional
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.test.TokenElementsTestTags
import com.tangem.core.ui.utils.getGreyScaleColorFilter

/**
 * Cryptocurrency icon driven entirely by the supplied [modifier]: the icon and the network badge
 * lay out within the size set by the modifier — !!!no fixed icon/badge size params!!!.
 * Use the more configurable [CurrencyIcon] when custom sizing is required.
 */
@Composable
fun TangemCurrencyIcon(state: CurrencyIconState, modifier: Modifier = Modifier, shouldDisplayNetwork: Boolean = true) {
    Box(modifier = modifier) {
        val iconModifier = Modifier.matchParentSize()

        when (state) {
            is CurrencyIconState.Loading -> LoadingIcon(modifier = iconModifier)
            is CurrencyIconState.Locked -> LockedIcon(modifier = iconModifier)
            is CurrencyIconState.Empty -> EmptyIcon(resId = state.resId, modifier = iconModifier)
            is CurrencyIconState.CoinIcon,
            is CurrencyIconState.FiatIcon,
            is CurrencyIconState.CustomTokenIcon,
            is CurrencyIconState.TokenIcon,
            is CurrencyIconState.PaymentAccount,
            is CurrencyIconState.PredictionAccount,
            is CurrencyIconState.CollectiblesAccount,
            is CurrencyIconState.MoneyAccount,
            is CurrencyIconState.CryptoPortfolio.Icon,
            is CurrencyIconState.CryptoPortfolio.Letter,
            -> {
                ContentIconContainer(
                    icon = state,
                    modifier = iconModifier,
                    shouldShowTopBadge = shouldDisplayNetwork,
                    networkBadgeSize = 14.dp,
                    networkBadgeBackground = TangemTheme.colors3.bg.secondary,
                )
            }
        }
    }
}

/**
 * Cryptocurrency icon with network badge
 *
 * TODO [separate domain from ui]([REDACTED_JIRA])
 *
 * @param state cryptocurrency icon config
 * @param modifier component modifier
 * @param shouldDisplayNetwork specifies whether to display network badge
 */
@Composable
fun CurrencyIcon(
    state: CurrencyIconState,
    modifier: Modifier = Modifier,
    shouldDisplayNetwork: Boolean = true,
    networkBadgeSize: Dp = 14.dp,
    networkBadgeBackground: Color = TangemTheme.colors3.bg.secondary,
    withFixedSize: Boolean = true,
    iconSize: Dp = 36.dp,
) {
    val outerSize = iconSize + 4.dp
    Box(
        modifier = modifier
            .conditional(withFixedSize) {
                size(size = outerSize)
            },
    ) {
        val iconModifier = Modifier
            .align(Alignment.Center)
            .conditional(withFixedSize) {
                size(iconSize)
            }

        when (state) {
            is CurrencyIconState.Loading -> LoadingIcon(modifier = iconModifier)
            is CurrencyIconState.Locked -> LockedIcon(modifier = iconModifier)
            is CurrencyIconState.Empty -> EmptyIcon(resId = state.resId, modifier = iconModifier)
            is CurrencyIconState.CoinIcon,
            is CurrencyIconState.FiatIcon,
            is CurrencyIconState.CustomTokenIcon,
            is CurrencyIconState.TokenIcon,
            is CurrencyIconState.PaymentAccount,
            is CurrencyIconState.PredictionAccount,
            is CurrencyIconState.CollectiblesAccount,
            is CurrencyIconState.MoneyAccount,
            is CurrencyIconState.CryptoPortfolio.Icon,
            is CurrencyIconState.CryptoPortfolio.Letter,
            -> {
                ContentIconContainer(
                    icon = state,
                    iconSize = iconSize,
                    modifier = iconModifier,
                    shouldShowTopBadge = shouldDisplayNetwork,
                    networkBadgeSize = networkBadgeSize,
                    networkBadgeBackground = networkBadgeBackground,
                )
            }
        }
    }
}

@Composable
internal fun LoadingIcon(modifier: Modifier = Modifier) {
    CircleShimmer(modifier = modifier)
}

@Composable
private fun LockedIcon(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    color = TangemTheme.colors3.bg.tertiary,
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun EmptyIcon(@DrawableRes resId: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            color = TangemTheme.colors3.bg.transparent.secondary,
            shape = CircleShape,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(resId),
            contentDescription = null,
            modifier = Modifier.size(size = 24.dp),
            tint = TangemTheme.colors3.icon.secondary,
        )
    }
}

@Composable
private fun BoxScope.ContentIconContainer(
    icon: CurrencyIconState,
    shouldShowTopBadge: Boolean,
    networkBadgeSize: Dp,
    networkBadgeBackground: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 36.dp,
) {
    val networkBadgeOffset = 4.dp
    val (alpha, colorFilter) = remember(icon.isGrayscale) {
        getGreyScaleColorFilter(icon.isGrayscale)
    }

    ContentIcon(
        modifier = modifier,
        icon = icon,
        iconSize = iconSize,
        alpha = alpha,
        colorFilter = colorFilter,
    )

    if (icon.topBadgeIconResId != null && shouldShowTopBadge) {
        CurrencyIconTopBadge(
            modifier = Modifier
                .offset(x = networkBadgeOffset, y = -networkBadgeOffset)
                .align(Alignment.TopEnd),
            iconResId = requireNotNull(icon.topBadgeIconResId),
            size = networkBadgeSize,
            alpha = alpha,
            colorFilter = colorFilter,
            background = networkBadgeBackground,
        )
    }

    if (icon.shouldShowCustomBadge) {
        CurrencyIconBottomBadge(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .testTag(TokenElementsTestTags.TOKEN_CUSTOM_DERIVATION_ICON),
        )
    }

    if (icon is CurrencyIconState.CryptoPortfolio && icon.hasPendingOperation) {
        CurrencyIconPendingOperationBadge(
            modifier = Modifier
                .offset(x = networkBadgeOffset, y = networkBadgeOffset)
                .align(Alignment.BottomEnd),
        )
    }
}