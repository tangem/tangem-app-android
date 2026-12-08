package com.tangem.features.moneyaccount.main.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class MoneyAccountEurVerifiedFeatureEntry(
    val userWalletId: UserWalletId,
    val orderId: String,
) : FeatureEntry