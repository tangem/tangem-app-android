package com.tangem.features.swap.v2.impl.notifications.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.common.ui.notifications.NotificationUM
import com.tangem.core.ui.components.notifications.Notification
import com.tangem.core.ui.res.TangemTheme
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.features.swap.v2.impl.notifications.entity.SwapNotificationUM
import kotlinx.collections.immutable.ImmutableList

internal fun LazyListScope.swapNotifications(
    notifications: ImmutableList<NotificationUM>,
    modifier: Modifier = Modifier,
    hasPaddingAbove: Boolean = false,
    isClickDisabled: Boolean = false,
) {
    itemsIndexed(
        items = notifications,
        key = { _, item -> item::class.java },
        contentType = { _, item -> item::class.java },
        itemContent = { i, item ->
            val topPadding = if (i == 0 && hasPaddingAbove) 0.dp else 12.dp
            Notification(
                config = item.config,
                modifier = modifier
                    .padding(top = topPadding)
                    .animateItem(),
                containerColor = when (item) {
                    is SwapNotificationUM.Error,
                    is SwapNotificationUM.Warning.ExpressGeneralError,
                    is NotificationUM.Error.TokenExceedsBalance,
                    is NotificationUM.Warning.NetworkFeeUnreachable,
                    is NotificationUM.Warning.HighFeeError,
                    -> TangemTheme.colors3.bg.secondary
                    else -> TangemTheme.colors3.bg.disabled
                },
                iconTint = when (item) {
                    is SwapNotificationUM.Warning.TradeTooHigh -> when (item.variant) {
                        PriceImpactWarning.Severe.TRADE_TOO_LARGE -> TangemTheme.colors3.icon.accent.red
                        PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED -> null
                    }
                    is SwapNotificationUM.Error,
                    is NotificationUM.Error.TokenExceedsBalance,
                    is NotificationUM.Warning,
                    -> null
                    is NotificationUM.Error -> TangemTheme.colors3.icon.accent.red
                    is NotificationUM.Info -> TangemTheme.colors3.icon.accent.blue
                },
                isEnabled = !isClickDisabled,
            )
        },
    )
}