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

    /**
     * Opens the linking sheet for a wallet that is not linked, then confirms the result against
     * [WalletsRepository.isWalletRegistered], which is what the backend checks on approval.
     *
     * The link status reports a wallet as linked when it cannot be linked at all (a card without cold registration
     * support, or whose first wallet is not secp256k1) and while the status is unknown. No sheet is shown for it, yet
     * the backend does not know the wallet and would refuse the approval, so [Result.Unavailable] is returned instead.
     */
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