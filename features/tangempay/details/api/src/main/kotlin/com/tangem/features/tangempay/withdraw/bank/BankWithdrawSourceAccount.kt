package com.tangem.features.tangempay.withdraw.bank

import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId

sealed interface BankWithdrawSourceAccount {

    val userWalletId: UserWalletId

    val product: TangemPayProduct

    val isEurAccount: Boolean
        get() = product == TangemPayProduct.BANKING_ACCOUNT_EUR

    data class Payment(override val userWalletId: UserWalletId) : BankWithdrawSourceAccount {
        override val product: TangemPayProduct
            get() = TangemPayProduct.PAYMENT_ACCOUNT
    }

    data class Money(
        override val userWalletId: UserWalletId,
        val productInstanceId: String?,
        val currency: MoneyAccountCurrency,
    ) : BankWithdrawSourceAccount {
        override val product: TangemPayProduct
            get() = when (currency) {
                MoneyAccountCurrency.USD -> TangemPayProduct.BANKING_ACCOUNT
                MoneyAccountCurrency.EUR -> TangemPayProduct.BANKING_ACCOUNT_EUR
            }
    }
}