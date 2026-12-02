package com.tangem.domain.models.tangempay

enum class TangemPayProduct {
    PAYMENT_ACCOUNT,
    BANKING_ACCOUNT,
    BANKING_ACCOUNT_EUR,
    ;
}

val TangemPayProduct.id: String
    get() = when (this) {
        TangemPayProduct.PAYMENT_ACCOUNT -> "PAYMENT_ACCOUNT"
        TangemPayProduct.BANKING_ACCOUNT -> "BANKING_ACCOUNT"
        TangemPayProduct.BANKING_ACCOUNT_EUR -> "BANKING_ACCOUNT_EUR"
    }