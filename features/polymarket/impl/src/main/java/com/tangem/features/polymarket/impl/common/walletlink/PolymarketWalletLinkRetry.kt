package com.tangem.features.polymarket.impl.common.walletlink

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.registration.WalletLinkRequester
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.TimeoutCancellationException
import javax.inject.Inject

internal class PolymarketWalletLinkRetry @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val walletLinkRequester: WalletLinkRequester,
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

        return if (requestLink(userWalletId)) action() else result
    }

    private suspend fun requestLink(userWalletId: UserWalletId): Boolean {
        val userWallet = getUserWalletUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e("Wallet link retry: wallet $userWalletId not found ($error)")
            return false
        }

        val linkResult = try {
            walletLinkRequester.requestLink(userWallet)
        } catch (e: TimeoutCancellationException) {
            TangemLogger.e("Wallet link retry: the link sheet never appeared for wallet $userWalletId", e)
            return false
        }

        return when (linkResult) {
            WalletLinkRequester.Result.Linked -> true
            WalletLinkRequester.Result.Dismissed -> {
                TangemLogger.i("Wallet link retry: the user declined to link wallet $userWalletId")
                declines.decline(userWalletId)
                false
            }
        }
    }
}