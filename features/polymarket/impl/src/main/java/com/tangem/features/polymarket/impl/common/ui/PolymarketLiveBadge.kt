package com.tangem.features.polymarket.impl.common.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.badge.TangemBadge
import com.tangem.core.ui.ds2.image.TangemIconUM
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_dot_12_filled

@Composable
internal fun PolymarketLiveBadge(modifier: Modifier = Modifier) {
    TangemBadge(
        modifier = modifier,
        text = resourceReference(R.string.prediction_event_live),
        variant = TangemBadge.Variant.Solid,
        status = TangemBadge.Status.Success,
        size = TangemBadge.Size.X4,
        iconStart = TangemIconUM.Icon(Icons.ic_dot_12_filled),
    )
}