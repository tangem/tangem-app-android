package com.tangem.domain.polymarket.usecase

import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.models.wallet.UserWalletId

class GetPredictionWithdrawSourceStatusUseCase(
    private val deriveAddresses: DerivePolymarketAddressesUseCase,
) {

    suspend operator fun invoke(
        userWalletId: UserWalletId,
        accountStatus: PredictionAccountStatusValue,
    ): CryptoCurrencyStatus? {
        val active = accountStatus as? PredictionAccountStatusValue.Active ?: return null
        val depositWallet = deriveAddresses.stored(userWalletId = userWalletId)?.depositWalletAddress ?: return null

        return active.depositStatus(currency = active.depositCurrency, address = depositWallet)
    }
}