package com.tangem.domain.jointaccount.model

import com.tangem.domain.models.currency.CryptoCurrency

data class JointOperationYield(
    val currency: CryptoCurrency.Token,
    val intent: JointYieldIntent,
)