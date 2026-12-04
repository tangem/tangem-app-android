package com.tangem.common.constants

data class MoneyAccountBankOfframpRoute(
    val productInstanceId: String,
    val rail: String,
    val bankAccountType: String,
    val beneficiaryType: String,
    val isThirdParty: Boolean,
    val accountNumber: String,
    val routingNumber: String,
)