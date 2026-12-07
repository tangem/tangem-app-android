package com.tangem.features.moneyaccount.main.model.converter

import com.tangem.domain.models.wallet.UserWalletId

internal interface MoneyAccountMainBlockIntents {

    fun onMoneyAccountNotStartedClicked(userWalletId: UserWalletId)

    fun onMoneyAccountActivatingClicked()

    fun onMoneyAccountCompleteVerificationClicked()

    fun onMoneyAccountFailedClicked(userWalletId: UserWalletId, customerId: String)

    fun onMoneyAccountClicked(userWalletId: UserWalletId)
}