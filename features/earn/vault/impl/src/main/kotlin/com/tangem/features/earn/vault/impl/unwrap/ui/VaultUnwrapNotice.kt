package com.tangem.features.earn.vault.impl.unwrap.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tangem.core.ui.components.currency.icon.CurrencyIcon
import com.tangem.core.ui.components.currency.icon.CurrencyIconState
import com.tangem.core.ui.ds2.messagebanner.TangemMessageBanner
import com.tangem.core.ui.ds2.messagebanner.CloseButton
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.stringResourceSafe
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.earn.vault.impl.product.VaultUnwrapTexts
import com.tangem.features.earn.vault.impl.unwrap.ui.state.VaultUnwrapNoticeUM

@Composable
internal fun VaultUnwrapNotice(state: VaultUnwrapNoticeUM, modifier: Modifier = Modifier) {
    val shown = state as? VaultUnwrapNoticeUM.Shown ?: return

    TangemMessageBanner(
        modifier = modifier,
        title = shown.title,
        description = shown.description,
        secondaryButton = TangemMessageBanner.Button(text = VaultUnwrapTexts.button, onClick = shown.onUnwrapClick),
        slotStart = shown.icon?.let { icon ->
            { CurrencyIcon(state = icon, shouldDisplayNetwork = false, iconSize = ICON_SIZE) }
        },
        slotEnd = {
            TangemMessageBanner.CloseButton(
                onClick = shown.onCloseClick,
                contentDescription = stringResourceSafe(R.string.common_close),
            )
        },
    )
}

private val ICON_SIZE = 40.dp

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VaultUnwrapNoticePreview() {
    TangemThemePreviewRedesign {
        VaultUnwrapNotice(
            state = VaultUnwrapNoticeUM.Shown(
                title = VaultUnwrapTexts.noticeTitle("WETH"),
                description = stringReference(
                    "0.0050 WETH ($17.55) is in your wallet. Unwrap it to ETH with one card tap.",
                ),
                icon = CurrencyIconState.Locked,
                onUnwrapClick = {},
                onCloseClick = {},
            ),
        )
    }
}