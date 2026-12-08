package com.tangem.domain.models.tangempay

import com.tangem.domain.models.account.MoneyAccountCurrency

enum class TangemPayProduct {
    PAYMENT_ACCOUNT,
    BANKING_ACCOUNT,
    BANKING_ACCOUNT_EUR,
}

val TangemPayProduct.id: String
    get() = when (this) {
        TangemPayProduct.PAYMENT_ACCOUNT -> "PAYMENT_ACCOUNT"
        TangemPayProduct.BANKING_ACCOUNT -> "BANKING_ACCOUNT"
        TangemPayProduct.BANKING_ACCOUNT_EUR -> "BANKING_ACCOUNT_EUR"
    }

val MoneyAccountCurrency.tangemPayProduct: TangemPayProduct
    get() = when (this) {
        MoneyAccountCurrency.USD -> TangemPayProduct.BANKING_ACCOUNT
        MoneyAccountCurrency.EUR -> TangemPayProduct.BANKING_ACCOUNT_EUR
    }