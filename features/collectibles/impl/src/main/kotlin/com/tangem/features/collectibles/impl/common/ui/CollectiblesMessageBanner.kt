package com.tangem.features.collectibles.impl.common.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.ds2.glowring.TangemGlowRing
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.extensions.TextReference

/**
 * A neutral [TangemMessageBanner] with a status-colored glow. The DS status variants also tint the background, which
 * the Packs design does not want, so the banner draws without its own ring and this one goes on top.
 */
@Composable
internal fun CollectiblesMessageBanner(
    title: TextReference,
    glow: TangemGlowRing.Variant,
    modifier: Modifier = Modifier,
    description: TextReference? = null,
    secondaryButton: TangemMessageBanner.Button? = null,
    slotEnd: (@Composable () -> Unit)? = null,
) {
    Box(modifier = modifier) {
        TangemMessageBanner(
            title = title,
            modifier = Modifier.fillMaxWidth(),
            showGlowRing = false,
            description = description,
            secondaryButton = secondaryButton,
            slotEnd = slotEnd,
        )
        TangemGlowRing(
            modifier = Modifier.matchParentSize(),
            variant = glow,
            cornerRadius = BANNER_CORNER_RADIUS,
        )
    }
}

/** The DS banner's corner radius when it has no `onClick`. */
private val BANNER_CORNER_RADIUS = 28.dp