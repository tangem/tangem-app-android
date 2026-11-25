package com.tangem.features.polymarket.impl.common.walletlink

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Outcome
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class PolymarketWalletLinkRetry @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val declines: PolymarketWalletLinkDeclines,
) {

    suspend fun <E, T> retryOnceLinked(
        userWalletId: UserWalletId,
        isNotAuthorized: (E) -> Boolean,
        action: suspend () -> Either<E, T>,
    ): Either<E, T> {
        val result = action()
        val error = result.leftOrNull() ?: return result
        if (!isNotAuthorized(error) || declines.isDeclined(userWalletId)) return result

        return if (relink(userWalletId)) action() else result
    }

    private suspend fun relink(userWalletId: UserWalletId): Boolean {
        val userWallet = getUserWalletUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e("Wallet link retry: wallet $userWalletId not found ($error)")
            return false
        }

        walletDeviceLinkRepository.forgetLink(userWallet).getOrElse { return false }

        return when (val outcome = ensureWalletLinkedUseCase.requestIfNeeded(userWallet)) {
            Outcome.Linked -> true
            Outcome.Dismissed -> {
                TangemLogger.i("Wallet link retry: the user declined to link wallet $userWalletId")
                declines.decline(userWalletId)
                false
            }
            Outcome.NotSupported, Outcome.StatusUnknown, Outcome.Unavailable -> {
                TangemLogger.e("Wallet link retry: wallet $userWalletId was not linked ($outcome)")
                false
            }
        }
    }
}