package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.domain.tangempay.repository.OnboardingRepository

class StoreTangemPayInitialDataUseCase(
    private val repository: OnboardingRepository,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        initialData: TangemPayInitialData,
    ): Either<Throwable, Unit> {
        return Either.catch { repository.storeInitialData(userWalletId = userWalletId, initialData = initialData) }
    }
}