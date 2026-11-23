package com.tangem.domain.moneyaccount.usecase

import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusFetcher
import com.tangem.domain.tangempay.flow.PaymentAccountStatusFetcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class FetchTangemPayAccountStatusesUseCase(
    private val paymentAccountStatusFetcher: PaymentAccountStatusFetcher,
    private val moneyAccountStatusFetcher: MoneyAccountStatusFetcher,
) {
    suspend operator fun invoke(userWalletId: UserWalletId) {
        coroutineScope {
            launch { paymentAccountStatusFetcher.invoke(PaymentAccountStatusFetcher.Params(userWalletId)) }
            launch { moneyAccountStatusFetcher.invoke(userWalletId) }
        }
    }
}