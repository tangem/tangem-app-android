package com.tangem.features.earn.impl.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.badge.TangemBadgeUM
import com.tangem.features.earn.product.api.product.EarnRisk
import com.tangem.features.earn.product.api.product.title

internal fun EarnRisk.toBadge(lowStatus: TangemBadge.Status): TangemBadgeUM = TangemBadgeUM(
    text = title(),
    status = when (this) {
        EarnRisk.Low -> lowStatus
        EarnRisk.Medium -> TangemBadge.Status.Warning
        EarnRisk.High -> TangemBadge.Status.Error
    },
    size = TangemBadge.Size.X4,
)

@Composable
internal fun EarnBadge(badge: TangemBadgeUM, modifier: Modifier = Modifier) {
    TangemBadge(
        text = badge.text,
        modifier = modifier,
        variant = badge.variant,
        status = badge.status,
        size = badge.size,
        iconStart = badge.iconStart,
        iconEnd = badge.iconEnd,
        contentDescription = badge.contentDescription,
    )
}