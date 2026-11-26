package com.tangem.features.moneyaccount.details.component

import com.tangem.domain.models.wallet.UserWalletId

interface MoneyAccountDetailsRequester {
    fun request(userWalletId: UserWalletId, action: MoneyAccountDetailsAction)
}

sealed interface MoneyAccountDetailsAction {
    data object AddFunds : MoneyAccountDetailsAction
}