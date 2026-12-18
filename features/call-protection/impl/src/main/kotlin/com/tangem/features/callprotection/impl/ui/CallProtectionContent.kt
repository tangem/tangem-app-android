package com.tangem.features.callprotection.impl.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.core.ui.res.generated.icons.Icons
import com.tangem.core.ui.res.generated.icons.ic_chevron_right_16
import com.tangem.core.ui.res.generated.icons.ic_warning_16_filled
import com.tangem.features.callprotection.impl.ui.state.CallProtectionUM

/**
 * Banner above [content] that slides in while a call is active and pushes [content] down. The banner draws behind
 * the status bar, so the part of the status-bar inset it covers is consumed for [content] — fully once the banner
 * is taller than the status bar, which keeps the screens' own status-bar padding from doubling the gap.
 */
@Composable
internal fun CallProtectionContent(
    state: CallProtectionUM,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    var bannerHeightPx by remember { mutableIntStateOf(0) }
    val statusBars = WindowInsets.statusBars
    val coveredInsets = remember(statusBars) {
        BannerCoveredInsets(statusBars = statusBars, bannerHeightPx = { bannerHeightPx })
    }
    val wavesReveal = animateFloatAsState(
        targetValue = if (state.isBannerVisible) 1f else 0f,
        label = "callProtectionWavesReveal",
    )
    val isWavesShown by remember { derivedStateOf { wavesReveal.value > 0f } }

    Box(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Above the content: screens may draw past their top edge (the wallet's expanded header background does)
            BannerSlot(
                isVisible = state.isBannerVisible,
                onClick = state.onBannerClick,
                modifier = Modifier
                    .zIndex(1f)
                    .onSizeChanged { bannerHeightPx = it.height },
            )
            content(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .consumeWindowInsets(coveredInsets),
            )
        }

        // Hangs over the top of the content: decoration only, touches pass through to the content below
        if (state.isBannerVisible || isWavesShown) {
            CallProtectionWaves(
                color = TangemTheme.colors3.bg.status.error,
                reveal = { wavesReveal.value },
                modifier = Modifier
                    .offset { IntOffset(x = 0, y = bannerHeightPx) }
                    .fillMaxWidth()
                    .height(16.dp),
            )
        }
    }

    CallProtectionWarningModal(state = state)
}

/**
 * The part of the status bar the banner covers. The banner height is read only when an inset consumer asks during
 * layout, so the sliding banner re-lays out the content instead of recomposing the whole app every frame.
 */
@Stable
private class BannerCoveredInsets(
    private val statusBars: WindowInsets,
    private val bannerHeightPx: () -> Int,
) : WindowInsets {
    override fun getTop(density: Density): Int = minOf(bannerHeightPx(), statusBars.getTop(density))
    override fun getBottom(density: Density): Int = 0
    override fun getLeft(density: Density, layoutDirection: LayoutDirection): Int = 0
    override fun getRight(density: Density, layoutDirection: LayoutDirection): Int = 0
}

// The Box stays composed when the banner is gone, so its last reported height is always 0
@Composable
private fun BannerSlot(isVisible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        AnimatedVisibility(
            visible = isVisible,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
        ) {
            CallProtectionBanner(onClick = onClick)
        }
    }
}

@Composable
private fun CallProtectionBanner(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(TangemTheme.colors3.bg.status.error)
            .clickable(role = Role.Button, onClick = onClick)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(space = 4.dp, alignment = Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(16.dp),
            imageVector = Icons.ic_warning_16_filled,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.staticDark.primary,
        )
        Text(
            modifier = Modifier.weight(weight = 1f, fill = false),
            text = stringResourceSafe(R.string.phone_call_protection_banner_title),
            style = TangemTheme.typography3.caption.medium,
            color = TangemTheme.colors3.text.staticDark.primary,
        )
        Icon(
            modifier = Modifier.size(16.dp),
            imageVector = Icons.ic_chevron_right_16,
            contentDescription = null,
            tint = TangemTheme.colors3.icon.staticDark.primary,
        )
    }
}

@Preview(widthDp = 360, heightDp = 640)
@Preview(widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CallProtectionContentPreview() {
    TangemThemePreviewRedesign {
        CallProtectionContent(
            state = CallProtectionUM(
                isBannerVisible = true,
                isWarningShown = false,
                isContactSupportAvailable = true,
                onBannerClick = {},
                onWarningDismiss = {},
                onGotItClick = {},
                onContactSupportClick = {},
            ),
            modifier = Modifier.fillMaxSize(),
        ) { contentModifier ->
            Box(modifier = contentModifier.background(TangemTheme.colors3.bg.primary))
        }
    }
}