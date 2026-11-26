package com.tangem.domain.wallets.usecase

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.registration.WalletLinkRequester
import kotlinx.coroutines.flow.firstOrNull
import javax.inject.Inject

/**
 * Gate for a user action of a feature behind mobile authentication: such a request fails for a wallet not linked to
 * this device, so the user is asked to link it first. Call it from the action, not around background requests — it
 * shows a sheet.
 */
class EnsureWalletLinkedUseCase @Inject constructor(
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val walletLinkRequester: WalletLinkRequester,
) {

    /** Returns `false` when the user closed the sheet or linking failed, so the action must not go on. */
    suspend operator fun invoke(userWallet: UserWallet): Boolean = when (requestIfNeeded(userWallet)) {
        Result.Linked, Result.NotSupported, Result.StatusUnknown -> true
        Result.Dismissed, Result.Unavailable -> false
    }

    suspend fun requestIfNeeded(userWallet: UserWallet): Result {
        if (!walletDeviceLinkRepository.canBeLinked(userWallet)) return Result.NotSupported

        val isLinked = walletDeviceLinkRepository.isLinked(userWallet).firstOrNull() ?: return Result.StatusUnknown
        if (isLinked) return Result.Linked

        return when (walletLinkRequester.requestLink(userWallet)) {
            WalletLinkRequester.Result.Linked -> Result.Linked
            WalletLinkRequester.Result.Dismissed -> Result.Dismissed
            WalletLinkRequester.Result.Unavailable -> Result.Unavailable
        }
    }

    enum class Result {
        Linked,

        /** The wallet can never be linked: no marker to read, no sheet to show. [invoke] lets the action go. */
        NotSupported,

        /**
         * The link markers could not be read. [invoke] lets the action go: asking every time would nag a wallet that
         * is most likely linked.
         */
        StatusUnknown,
        Dismissed,
        Unavailable,
    }
}