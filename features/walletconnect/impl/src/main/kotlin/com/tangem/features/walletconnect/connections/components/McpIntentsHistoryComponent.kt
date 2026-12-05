package com.tangem.features.walletconnect.connections.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tangem.core.decompose.context.AppComponentContext
import com.tangem.core.decompose.model.getOrCreateModel
import com.tangem.core.ui.decompose.ComposableBottomSheetComponent
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.walletconnect.connections.model.McpIntentsHistoryModel
import com.tangem.features.walletconnect.connections.ui.McpIntentsHistoryBS

internal class McpIntentsHistoryComponent(
    appComponentContext: AppComponentContext,
    private val params: Params,
) : AppComponentContext by appComponentContext, ComposableBottomSheetComponent {

    private val model: McpIntentsHistoryModel = getOrCreateModel(params)

    override fun dismiss() {
        params.callback.onIntentsHistoryDismiss()
    }

    @Composable
    override fun BottomSheet() {
        val state by model.uiState.collectAsStateWithLifecycle()

        McpIntentsHistoryBS(state = state)
    }

    data class Params(
        val sessionId: String,
        val walletId: UserWalletId,
        val agentName: String,
        val analyticsAgentName: String,
        val connectedAtMillis: Long,
        val callback: ModelCallback,
    )

    interface ModelCallback {
        fun onIntentsHistoryDismiss()
    }
}