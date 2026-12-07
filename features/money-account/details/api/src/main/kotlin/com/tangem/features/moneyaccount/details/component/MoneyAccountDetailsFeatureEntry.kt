package com.tangem.features.moneyaccount.details.component

import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.wallet.UserWalletId

data class MoneyAccountDetailsFeatureEntry(
    val userWalletId: UserWalletId,
    val isOpenedFromKycPush: Boolean = false,
    val currency: MoneyAccountCurrency = MoneyAccountCurrency.USD,
) : FeatureEntry