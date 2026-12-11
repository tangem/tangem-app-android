package com.tangem.domain.jointaccount.model

import com.tangem.domain.models.currency.CryptoCurrency

data class JointOperationTransfer(
    override val currency: CryptoCurrency,
    val intent: JointTransferIntent,
    override val feeWithdraw: JointYieldIntent.Withdraw? = null,
) : JointOperationSubject