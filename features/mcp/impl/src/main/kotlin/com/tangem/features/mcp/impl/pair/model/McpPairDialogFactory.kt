package com.tangem.features.mcp.impl.pair.model

import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage
import com.tangem.core.ui.message.EventMessageAction
import com.tangem.features.mcp.impl.R
import com.tangem.utils.annotations.RemoveWithToggle

internal object McpPairDialogFactory {

    fun retryLater() = DialogMessage(
        title = resourceReference(R.string.common_something_went_wrong),
        message = resourceReference(R.string.common_try_again_later),
    )

    fun noCompatibleWallet() = DialogMessage(
        title = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_title),
        message = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_description),
    )

    @RemoveWithToggle("AND_19455_MCP_WALLET_LINKING_ENABLED")
    fun walletNeedsSync() = DialogMessage(
        title = resourceReference(R.string.mcp_connection_request_wallet_needs_sync_title),
        message = resourceReference(R.string.mcp_connection_request_wallet_needs_sync_description),
        firstActionBuilder = {
            EventMessageAction(
                title = resourceReference(R.string.common_got_it),
                onClick = onDismissRequest,
            )
        },
    )
}