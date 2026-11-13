package com.tangem.features.mcp.impl.pair.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.tangem.core.ui.ds2.modalstatus.TangemModalStatus
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.res.TangemTheme
import com.tangem.core.ui.res.TangemThemePreviewRedesign
import com.tangem.features.mcp.impl.R
import com.tangem.features.mcp.impl.pair.model.McpPairUM

@Composable
internal fun McpLinkWalletContent(state: McpPairUM.LinkWallet, modifier: Modifier = Modifier) {
    TangemModalStatus(
        modifier = modifier,
        variant = TangemModalStatus.Variant.Warning,
        title = resourceReference(R.string.warning_link_wallet_title),
        description = resourceReference(
            if (state.isColdWallet) {
                R.string.warning_link_wallet_cold_message
            } else {
                R.string.warning_link_wallet_hot_message
            },
        ),
    )
}

@Preview(widthDp = 360, showBackground = true)
@Preview(widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun McpLinkWalletContentPreview() {
    TangemThemePreviewRedesign {
        McpLinkWalletContent(
            state = McpPairUM.LinkWallet(isColdWallet = true, isLoading = false, onLink = {}),
            modifier = Modifier.background(TangemTheme.colors3.bg.secondary),
        )
    }
}