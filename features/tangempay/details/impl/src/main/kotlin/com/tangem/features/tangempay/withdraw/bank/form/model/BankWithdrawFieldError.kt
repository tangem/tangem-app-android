package com.tangem.features.tangempay.withdraw.bank.form.model

internal enum class BankWithdrawFieldError {
    Required,
    InvalidFormat,
    InvalidRoutingNumber,
    InvalidClabe,
    InvalidIban,
    IbanOutsideSepa,
    NonLatin,
}