package com.tangem.features.walletconnect.connections.routes

import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.serialization.Serializable

@Serializable
internal sealed class WcConnectionsBottomSheetConfig {
    @Serializable
    data class ConnectedApp(val topic: String) : WcConnectionsBottomSheetConfig()

    @Serializable
    data class McpSession(val sessionId: String, val walletName: String) : WcConnectionsBottomSheetConfig()

    @Serializable
    data class McpIntentsHistory(
        val sessionId: String,
        val walletId: UserWalletId,
        val agentName: String,
        val analyticsAgentName: String,
        val connectedAtMillis: Long,
    ) : WcConnectionsBottomSheetConfig()
}