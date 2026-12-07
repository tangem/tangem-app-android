package com.tangem.domain.jointaccount.model

import com.tangem.domain.models.currency.CryptoCurrency

data class JointOperationYield(
    override val currency: CryptoCurrency.Token,
    val intent: JointYieldIntent,
    override val feeWithdraw: JointYieldIntent.Withdraw? = null,
) : JointOperationSubject