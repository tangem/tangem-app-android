package com.tangem.domain.hotwallet

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.domain.hotwallet.repository.HotWalletRepository
import com.tangem.domain.models.wallet.UserWalletId

/**
 * Tells whether a saved mobile wallet is the first one this install has ever had. The first one is remembered when it
 * is saved, or on wallets load for mobile wallets saved before this was tracked, and deleting it changes nothing.
 */
class IsFirstMobileWalletUseCase(
    private val hotWalletRepository: HotWalletRepository,
) {

    suspend operator fun invoke(userWalletId: UserWalletId): Boolean = Either.catch {
        hotWalletRepository.isFirstMobileWallet(userWalletId)
    }.getOrElse { false }
}