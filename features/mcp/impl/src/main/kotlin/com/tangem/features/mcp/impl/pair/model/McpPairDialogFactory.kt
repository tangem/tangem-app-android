package com.tangem.features.mcp.impl.pair.model

import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.message.DialogMessage

internal object McpPairDialogFactory {

    fun retryLater() = DialogMessage(
        title = resourceReference(R.string.common_something_went_wrong),
        message = resourceReference(R.string.common_try_again_later),
    )

    fun noCompatibleWallet() = DialogMessage(
        title = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_title),
        message = resourceReference(R.string.mcp_connection_request_no_compatible_wallet_description),
    )
}