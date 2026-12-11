package com.tangem.domain.wallets.usecase

import arrow.core.Either
import com.tangem.domain.wallets.hot.HotWalletAccessor
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.hot.sdk.model.UnlockHotWallet

class UnlockHotWalletContextualUseCase(
    private val hotWalletAccessor: HotWalletAccessor,
) {

    suspend operator fun invoke(hotWalletId: HotWalletId): Either<Throwable, UnlockHotWallet> {
        return Either.catch {
            hotWalletAccessor.unlockContextual(hotWalletId)
        }
    }

    suspend operator fun invoke(hotWalletId: HotWalletId, auth: HotAuth): Either<Throwable, UnlockHotWallet> {
        return Either.catch {
            hotWalletAccessor.unlockContextual(hotWalletId, auth)
        }
    }
}