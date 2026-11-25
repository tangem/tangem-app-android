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
        Outcome.Linked, Outcome.NotSupported, Outcome.StatusUnknown -> true
        Outcome.Dismissed, Outcome.Unavailable -> false
    }

    suspend fun requestIfNeeded(userWallet: UserWallet): Outcome {
        if (!walletDeviceLinkRepository.canBeLinked(userWallet)) return Outcome.NotSupported

        val isLinked = walletDeviceLinkRepository.isLinked(userWallet).firstOrNull() ?: return Outcome.StatusUnknown
        if (isLinked) return Outcome.Linked

        return when (walletLinkRequester.requestLink(userWallet)) {
            WalletLinkRequester.Result.Linked -> Outcome.Linked
            WalletLinkRequester.Result.Dismissed -> Outcome.Dismissed
            WalletLinkRequester.Result.Unavailable -> Outcome.Unavailable
        }
    }

    enum class Outcome {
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