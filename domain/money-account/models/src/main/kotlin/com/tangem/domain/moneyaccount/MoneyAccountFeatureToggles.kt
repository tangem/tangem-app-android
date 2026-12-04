package com.tangem.domain.moneyaccount

interface MoneyAccountFeatureToggles {
    val isMxnEnabled: Boolean
    val isYieldModeEnabled: Boolean
    val isBankWithdrawFeeBreakdownEnabled: Boolean
    val isEurEnabled: Boolean
    val isBankDetailsScreenLoadingEnabled: Boolean
}