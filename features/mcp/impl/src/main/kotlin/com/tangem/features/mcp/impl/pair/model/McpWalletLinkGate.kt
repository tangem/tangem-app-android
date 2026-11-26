package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Outcome
import com.tangem.features.mcp.api.McpFeatureToggles
import javax.inject.Inject

/** Asks the user to link the wallet to this device before an agent is authorized to use it. */
internal class McpWalletLinkGate @Inject constructor(
    private val mcpFeatureToggles: McpFeatureToggles,
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
) {

    val isEnabled: Boolean
        get() = mcpFeatureToggles.isWalletLinkingEnabled

    /** Wallets that can't be linked are not offered to an agent at all. */
    fun canBeLinked(wallet: UserWallet): Boolean = walletDeviceLinkRepository.canBeLinked(wallet)

    /** Opens the linking sheet for a wallet that is not linked. */
    suspend fun ensureLinked(wallet: UserWallet): McpLinkResult {
        if (!isEnabled) return McpLinkResult.Linked

        return when (ensureWalletLinkedUseCase.requestIfNeeded(wallet)) {
            Outcome.Linked -> McpLinkResult.Linked
            Outcome.NotSupported -> McpLinkResult.NotSupported
            Outcome.Dismissed -> McpLinkResult.Dismissed
            Outcome.StatusUnknown, Outcome.Unavailable -> McpLinkResult.TryLater
        }
    }

    /**
     * Links [wallet] again after the backend refused an approval because it is not linked to this device.
     *
     * The network layer also drops the stale link mark on such a refusal, but asynchronously, so it is forgotten here
     * first: otherwise the stale mark could still be read as linked and the retry refused again.
     */
    suspend fun relink(wallet: UserWallet): McpLinkResult {
        return walletDeviceLinkRepository.forgetLink(wallet).fold(
            ifLeft = { McpLinkResult.TryLater },
            ifRight = { ensureLinked(wallet) },
        )
    }
}