package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.hot.sdk.model.UnlockHotWallet

class ProduceTangemPayHotInitialDataUseCase(
    private val repository: OnboardingRepository,
) {

    suspend operator fun invoke(hotWallet: UserWallet.Hot, unlockHotWallet: UnlockHotWallet): Either<Throwable, Unit> {
        return repository.produceHotInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)
    }
}