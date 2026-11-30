package com.tangem.features.polymarket.impl.common.walletlink

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.walletlink.PolymarketWalletRelinker
import com.tangem.domain.wallets.registration.WalletDeviceLinkRepository
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase
import com.tangem.domain.wallets.usecase.EnsureWalletLinkedUseCase.Result
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.utils.logging.TangemLogger
import javax.inject.Inject

internal class PolymarketWalletLinkRetry @Inject constructor(
    private val getUserWalletUseCase: GetUserWalletUseCase,
    private val walletDeviceLinkRepository: WalletDeviceLinkRepository,
    private val ensureWalletLinkedUseCase: EnsureWalletLinkedUseCase,
    private val declines: PolymarketWalletLinkDeclines,
) : PolymarketWalletRelinker {

    suspend fun <E, T> retryOnceLinked(
        userWalletId: UserWalletId,
        isNotAuthorized: (E) -> Boolean,
        action: suspend () -> Either<E, T>,
    ): Either<E, T> = retryOnceLinked(
        userWalletId = userWalletId,
        result = action(),
        isNotAuthorized = isNotAuthorized,
        retry = { action() },
    )

    suspend fun <E, T> retryOnceLinked(
        userWalletId: UserWalletId,
        result: Either<E, T>,
        isNotAuthorized: (E) -> Boolean,
        retry: suspend (refusal: E) -> Either<E, T>,
    ): Either<E, T> {
        val error = result.leftOrNull() ?: return result
        if (!isNotAuthorized(error) || !relink(userWalletId)) return result

        val retried = retry(error)
        if (retried.leftOrNull()?.let(isNotAuthorized) == true) stopAsking(userWalletId)
        return retried
    }

    override suspend fun relink(userWalletId: UserWalletId): Boolean {
        if (declines.isDeclined(userWalletId)) return false

        val userWallet = getUserWalletUseCase(userWalletId).getOrElse { error ->
            TangemLogger.e("Wallet link retry: wallet $userWalletId not found ($error)")
            return false
        }

        walletDeviceLinkRepository.forgetLink(userWallet).getOrElse { return false }

        return when (val outcome = ensureWalletLinkedUseCase.requestIfNeeded(userWallet)) {
            Result.Linked -> true
            Result.Dismissed -> {
                TangemLogger.i("Wallet link retry: the user declined to link wallet $userWalletId")
                declines.decline(userWalletId)
                false
            }
            Result.NotSupported -> {
                TangemLogger.i("Wallet link retry: wallet $userWalletId cannot be linked, not asking again")
                declines.decline(userWalletId)
                false
            }
            Result.StatusUnknown, Result.Unavailable -> {
                TangemLogger.e("Wallet link retry: wallet $userWalletId was not linked ($outcome)")
                false
            }
        }
    }

    override fun stopAsking(userWalletId: UserWalletId) {
        TangemLogger.i("Wallet link retry: wallet $userWalletId is refused after linking, not asking again")
        declines.decline(userWalletId)
    }
}