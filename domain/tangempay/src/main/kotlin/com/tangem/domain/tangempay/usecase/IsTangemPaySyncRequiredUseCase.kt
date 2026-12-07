package com.tangem.domain.tangempay.usecase

import arrow.core.Either
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.utils.logging.TangemLogger

class IsTangemPaySyncRequiredUseCase(
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
) {

    suspend operator fun invoke(userWalletId: UserWalletId): Either<TangemPayApiError, Boolean> {
        return paymentAccountStatusFetcher(userWalletId)
            .map { isNotSynced(userWalletId) }
            .mapLeft { throwable ->
                TangemLogger.e("Unable to fetch the Tangem Pay status", throwable)
                TangemPayApiError.Unspecified
            }
    }

    private suspend fun isNotSynced(userWalletId: UserWalletId): Boolean {
        val status = paymentAccountStatusSupplier.getSyncOrNull(userWalletId)?.value
        return status is PaymentAccountStatusValue.Error.NotSynced
    }
}