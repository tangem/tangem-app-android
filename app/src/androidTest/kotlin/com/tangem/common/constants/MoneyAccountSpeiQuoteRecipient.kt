package com.tangem.common.constants

data class MoneyAccountSpeiQuoteRecipient(
    val currency: String,
    val rail: String,
    val isThirdParty: Boolean,
    val accountNumber: String,
    val firstName: String,
    val lastName: String,
)