package com.tangem.features.polymarket.impl.positiondetails.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_info_16
import com.tangem.core.ui.res.generated.icons.ic_info_20
import com.tangem.features.polymarket.impl.positiondetails.ui.state.PolymarketPositionDetailsUM.Notice

private val PhaseTwoBannerCornerRadius = 28.dp

@Composable
internal fun PolymarketPositionNotice(notice: Notice, modifier: Modifier = Modifier, isPhaseTwo: Boolean = false) {
    val (title, description) = when (notice) {
        Notice.Pending -> R.string.prediction_positions_pending_title to
            R.string.prediction_positions_pending_description
        Notice.Disputed -> R.string.prediction_positions_disputed_title to
            R.string.prediction_positions_disputed_description
    }
    if (isPhaseTwo) {
        Box(modifier = modifier) {
            TangemMessageBanner(
                title = resourceReference(title),
                description = resourceReference(description),
                variant = TangemMessageBanner.Variant.Light,
                showGlowRing = false,
                slotEnd = {
                    Icon(
                        imageVector = Icons.ic_info_20,
                        contentDescription = null,
                        tint = TangemTheme.colors3.icon.primary,
                        modifier = Modifier.size(20.dp),
                    )
                },
            )
            TangemGlowRing(
                modifier = Modifier.matchParentSize(),
                variant = TangemGlowRing.Variant.Warning,
                cornerRadius = PhaseTwoBannerCornerRadius,
            )
        }
    } else {
        TangemMessageBanner(
            modifier = modifier,
            title = resourceReference(title),
            description = resourceReference(description),
            variant = TangemMessageBanner.Variant.Warning,
            slotEnd = {
                Icon(
                    imageVector = Icons.ic_info_16,
                    contentDescription = null,
                    tint = TangemTheme.colors3.icon.secondary,
                    modifier = Modifier.size(16.dp),
                )
            },
        )
    }
}