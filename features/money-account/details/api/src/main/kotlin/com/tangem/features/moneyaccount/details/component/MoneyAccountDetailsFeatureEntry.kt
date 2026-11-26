package com.tangem.features.moneyaccount.details.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.wallet.UserWalletId

data class MoneyAccountDetailsFeatureEntry(
    val userWalletId: UserWalletId,
    val isOpenedFromKycPush: Boolean = false,
) : FeatureEntry