package com.tangem.domain.moneyaccount.usecase

import arrow.core.Either
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.usecase.ProduceTangemPayInitialDataUseCase

class RenewTangemPaySessionUseCase(
    private val produceTangemPayInitialDataUseCase: ProduceTangemPayInitialDataUseCase,
    private val fetchTangemPayAccountStatusesUseCase: FetchTangemPayAccountStatusesUseCase,
) {
    suspend operator fun invoke(userWalletId: UserWalletId): Either<Throwable, Unit> {
        return produceTangemPayInitialDataUseCase(userWalletId).onRight {
            fetchTangemPayAccountStatusesUseCase(userWalletId)
        }
    }
}