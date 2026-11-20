package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.mcp.api.McpFeatureToggles
import javax.inject.Inject

/** Asks the user to link the wallet to this device before an agent is authorized to use it. */
internal class McpWalletLinkGate @Inject constructor(
    private val mcpFeatureToggles: McpFeatureToggles,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
) {

    val isEnabled: Boolean
        get() = mcpFeatureToggles.isWalletLinkingEnabled

    /** @return true when the wallet may be authorized: linked, or linking is not enabled. */
    suspend fun ensureLinked(wallet: UserWallet): Boolean {
        return !isEnabled || ensureWalletLinkedUseCase(wallet)
    }
}