package com.tangem.features.account

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.wallet.UserWalletId

sealed interface AccountFeatureEntry : FeatureEntry {

    data class CreateAccount(
        val userWalletId: UserWalletId,
    ) : AccountFeatureEntry

    /** Crypto account intro for callers that can't tell which wallet: it asks, then opens [CreateAccount]. */
    data class CryptoAccountIntro(
        val source: AnalyticsParam.ScreensSources,
    ) : AccountFeatureEntry

    data class AccountDetails(
        val account: Account.CryptoPortfolio,
    ) : AccountFeatureEntry

    data class ArchivedAccountList(
        val userWalletId: UserWalletId,
    ) : AccountFeatureEntry
}