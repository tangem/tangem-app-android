package com.tangem.features.account

import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.wallet.UserWalletId

sealed interface AccountEntry : FeatureEntry {

    data class CreateAccount(
        val userWalletId: UserWalletId,
    ) : AccountEntry

    /** Crypto account intro for callers that can't tell which wallet: it asks, then opens [CreateAccount]. */
    data class CryptoAccountIntro(
        val source: AnalyticsParam.ScreensSources,
    ) : AccountEntry

    data class AccountDetails(
        val account: Account.CryptoPortfolio,
    ) : AccountEntry

    data class ArchivedAccountList(
        val userWalletId: UserWalletId,
    ) : AccountEntry
}