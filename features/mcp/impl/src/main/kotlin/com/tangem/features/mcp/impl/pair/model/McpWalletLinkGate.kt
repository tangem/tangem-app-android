package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletLinkRequester.Result
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.mcp.api.McpFeatureToggles
import javax.inject.Inject

/** Asks the user to link the wallet to this device before an agent is authorized to use it. */
internal class McpWalletLinkGate @Inject constructor(
    private val mcpFeatureToggles: McpFeatureToggles,
    private val walletsRepository: WalletsRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
) {

    val isEnabled: Boolean
        get() = mcpFeatureToggles.isWalletLinkingEnabled

    suspend fun ensureLinked(wallet: UserWallet): Result {
        if (!isEnabled) return Result.Linked
        val result = ensureWalletLinkedUseCase.requestIfNeeded(wallet)
        return if (result == Result.Linked && !walletsRepository.isWalletRegistered(wallet.walletId)) {
            Result.Unavailable
        } else {
            result
        }
    }
}