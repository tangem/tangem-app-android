package com.tangem.features.mcp.impl.pair.model

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.registration.WalletLinkRequester.Result
import com.tangem.domain.wallets.repository.WalletsRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.features.mcp.api.McpFeatureToggles
import javax.inject.Inject

/** Asks the user to link the wallet to this device before an agent is authorized to use it. */
internal class McpWalletLinkGate @Inject constructor(
    private val mcpFeatureToggles: McpFeatureToggles,
    private val walletsRepository: WalletsRepository,
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
) {

    val isEnabled: Boolean
        get() = mcpFeatureToggles.isWalletLinkingEnabled

    /** Wallets that can't be linked are not offered to an agent at all. */
    fun canBeLinked(wallet: UserWallet): Boolean = walletDeviceLinkRepository.canBeLinked(wallet)

    /**
     * Opens the linking sheet for a wallet that is not linked, then re-checks the registration marker.
     *
     * The link status lets a wallet through without the sheet when its markers can't be read, while
     * [WalletsRepository.isWalletRegistered] reads the same markers as "not registered" then, so such a wallet gets
     * [Result.Unavailable] instead of an approval the backend would refuse.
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

    /** Links [wallet] again after the backend refused an approval because it is not linked to this device. */
    suspend fun relink(wallet: UserWallet): Result {
        walletDeviceLinkRepository.forgetLink(wallet)
        return ensureLinked(wallet)
    }
}