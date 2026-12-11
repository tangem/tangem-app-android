package com.tangem.domain.hotwallet

import arrow.core.Either
import arrow.core.getOrElse
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.common.wallets.hotWalletsCount
import com.tangem.domain.hotwallet.repository.HotWalletRepository

/**

 *


 */
class MarkMobileWalletCreatedUseCase(
    private val hotWalletRepository: HotWalletRepository,
    private val userWalletsListRepository: UserWalletsListRepository,
) {

    /** @return true when the mobile wallet just saved is the first one */
    suspend operator fun invoke(): Boolean = Either.catch {
        val wasCreatedBefore = hotWalletRepository.markMobileWalletCreated()
        !wasCreatedBefore && userWalletsListRepository.userWalletsSync().hotWalletsCount() == 1
    }.getOrElse { false }
}